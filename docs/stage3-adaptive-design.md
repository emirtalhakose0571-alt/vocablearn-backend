# Stage 3 Design — Adaptive Selection, Spaced Repetition, Template Engine

Status: ready to implement. Scope: backend `com.vocablearn.adaptive` (new), `exercise/session` (new, shared),
small edits in `exercise/categoryquiz`, `exercise/dto`, `exercise/event`, `exercise/quiz`, `analysis`; frontend
`features/adaptive` + `app/practice`. No external AI/LLM: everything below is rules, counters and seeded randomness.

## 0. Facts the design is built on (verified in the repo)

| Fact | Consequence |
|---|---|
| `VocabularyWord`, `ConjunctionEntry`, `ModalEntry` all have `englishTerm`, `turkishMeaning`, nullable `exampleSentence` and implement `Learnable` | one template engine over three kinds |
| Vocab: 936 words, 112 have no example sentence; of 824 with one, 593 contain the term verbatim, 229 only in an inflected form (`adopt` → `adopting`), 2 never (typos in term) | blanking needs an inflection-aware matcher and a fallback template |
| 187 vocab terms and 178 meanings repeat across passages (same word, different ids) | distractors must be deduped by normalised text, not by id |
| Conjunctions: 159, only 89 have an example (all match verbatim); 12 terms contain `...` (`not only ... but also`); some examples contain alternates (`in/by contrast`); a few have an empty meaning | multi-part blanks; reject sentences with `/` next to the blank; meaning-based templates need a non-blank meaning |
| Modals: 73, all have examples, but terms are patterns (`must have V3`, `be able to`, `would rather + V1 (than V1)`); only 38 match verbatim; 9 terms repeat across categories | needs a pattern compiler (`ModalPattern`) |
| Past-exam questions: 1201 in 6 sets (`quiz_sets.kind`), `quiz_questions.skill_keys` filled; GRAMMAR set classified by `GrammarFormClassifier` into `form:*` / `mword:*` concepts | `form:`/`mword:` concepts are practised through real GRAMMAR questions |
| `UserConceptState.schedule()` (in `AnswerAnalyzer`) already does SM-2: wrong → due in 10 min, `reps=0`, `lapses++`; correct-and-due → interval 1d, 3d, then ×ease; correct-but-not-due → unchanged | Stage 3 does **not** write SRS state; it only publishes `ExerciseAnsweredEvent` |
| V8-migrated rows: `reps=0, lapses=0, interval_days=0, attempts>0, due_at=last_practiced_at` | exact SQL predicate for the legacy backlog (finding b) |
| Category quiz: `itemId == correct option id`, graded by `IdEqualityGrading` on client-sent ids | client both knows the answer and can claim any id (finding a) |
| Jackson is v3 (`tools.jackson.databind.ObjectMapper`); tests run H2 `create-drop` with Flyway off; seeders run in tests | JSON payload in a `TEXT` column; entity must map without DB-specific types |

## 1. Architecture

```
core ← content ← exercise ← analysis ← adaptive        (nothing depends on adaptive)
                   └ exercise/session  (new: server-issued sessions, used by categoryquiz AND adaptive)
```

### 1.1 New / changed backend classes

`exercise/session` (always on):
- `ExerciseSession` (entity, table `exercise_session`), `ExerciseSessionRepository`
- `SessionPayload`, `IssuedItem`, `IssuedOption`, `IssuedPair` — Lombok `@Data @NoArgsConstructor` POJOs serialised as JSON
- `ExerciseSessionService` — `create`, `loadOpen`, `save`, `reviewedToday`, `purgeExpired`

`exercise/categoryquiz`: `IssuedQuizSupport` (new), three services + controllers changed (§7).
`exercise/event/AnswerSource`: add `ADAPTIVE`.
`exercise/quiz/QuizAnswerServiceImpl.outcomesFor(...)`: make `public static` (adaptive reuses it for exam items).
`analysis/WeaknessQueryService`: add one method (§1.2).

`adaptive` (all beans annotated `@AdaptiveModule`):

| Class | Role |
|---|---|
| `AdaptiveModule` | meta-annotation: `@ConditionalOnProperty(prefix="app.modules", name={"adaptive.enabled","analysis.enabled"}, havingValue="true", matchIfMissing=true)` (adaptive needs analysis beans) |
| `AdaptiveParams` | all constants of §3–§5 (`public static final`) |
| `AdaptiveConfig` | `@Bean @ConditionalOnMissingBean Clock clock()` → `Clock.systemUTC()` |
| `AdaptiveController` | REST, §2 |
| `AdaptiveSessionService` / `Impl` | create session, grade answers, summary |
| `ContentIndex` | immutable in-memory snapshot of content (§1.3) |
| `SessionPlanner` | quotas + selection (§3); returns `List<PlannedUnit>` |
| `WeightedSampler` | pure static helpers (§3.2) |
| `TemplateEngine` | `PlannedUnit` → `IssuedItem` (§4) |
| `BlankMaker`, `ModalPattern`, `TextNorm`, `TemplateValidator` | pure static helpers (§4) |
| `DistractorSelector` | §5 |
| `dto/*` | records of §2 |

`PlannedUnit` = `record PlannedUnit(Reason reason, String conceptKey, String skillKey, Long quizQuestionId, int reps, int lapses)`
(`conceptKey` set for vocab/conj/modal units, `quizQuestionId` for exam units). `enum Reason { DUE, WEAK, NEW, EXAM }`.

### 1.2 Analysis read API addition

```java
record ConceptState(String conceptKey, String kind, String skillKey, double weakness, int attempts,
        int reps, int lapses, double intervalDays, Instant dueAt, Instant lastSeenAt) {}
/** Every concept row of the user, including collateral-only rows (attempts == 0). One query. */
List<ConceptState> conceptStates(Long userId);
```
Impl: `conceptStateRepository.findByUserId(userId)` mapped with `weaknessAt(now)`. The planner calls this **once** per
session and derives due / seen / collateral-only sets in Java (≤ ~1200 rows). Also used: `topWeakSkills`,
`skillWeights`, `confusedConceptsFor`, `recentlySeenItemRefs`. (`dueItems`, `weakConcepts` stay for other callers.)

### 1.3 `ContentIndex`

Built lazily on first use inside a read-only transaction (seeders have finished by then), cached in a `volatile` field;
`void reload()` for tests. Holds plain records (no entities, no lazy loading):

```java
record VocabItem(long id, long passageId, int passageOrder, int order, String term, String meaning, String example) {}
record ConjItem(long id, long categoryId, int categoryOrder, int order, String group, String term, String meaning, String example) {}
record ModalItem(long id, long categoryId, int categoryOrder, int order, String function, String term, String meaning, String example) {}
record ExamItem(long id, String setKind, List<String> skillKeys, Set<String> formCodes, Set<String> modalWords) {}
```
- `group`/`function` = category title up to the first `(`, trimmed (same rule as `CategoryQuizGenerator.groupName`).
- `ExamItem.formCodes/modalWords`: for GRAMMAR questions, from `GrammarFormClassifier.classifyOption(correctOptionText)`
  (`FormTag.code()`, `FormTag.modalWord()`, nulls skipped); empty sets otherwise.
- Lookups: `byConceptKey`, `conceptsBySkill` (`vocab.passage.{id}`, `conj.cat.{id}`, `modal.cat.{id}`),
  `examBySkill` (each key in `skill_keys`), `examBySetKind`, `examByForm`, `examByModalWord`, `allOfKind(kind)`.
- `corpus`: `List<String>` of sentences for generated cloze items (§4.3): all `PassageSentence.englishText` +
  `promptText` of TRANSLATION and RESTATEMENT questions; kept only if `40 ≤ length ≤ 260` and not containing `----`.
- `supportedSkills()` = keys of `conceptsBySkill` ∪ keys of `examBySkill` ∪ keys of `readingBySkill`.
- v0.1 addition: `readingById` / `readingBySkill` hold the passages' comprehension questions (`ReadingItem`, with the
  passage text). A weak `reading.*` skill draws them in the weak bucket, and the exam bucket has a `READING` arm
  weighted by the mean reading weakness. At most one question per passage and `AdaptiveParams.maxReading(size)`
  (20 %, min 1) per session. Rendered as type `READING` (template `READING_QUESTION`, options A–E, passage in
  `context`); graded like exam items, logged with the passage page's item ref `cq:<id>`.

## 2. API

All under `/api/adaptive`, authenticated (default rule), JSON.

### 2.1 `POST /api/adaptive/sessions`
Request `{ "size": 15 }` (optional; clamp to `[5, 30]`, default 15).
Response `AdaptiveSessionDto`:
```json
{ "sessionId": "uuid", "expiresAt": "2026-…Z",
  "plan": { "due": 6, "weak": 4, "fresh": 2, "exam": 3 },
  "focusSkills": [ { "skillKey": "conj.cat.3", "label": "ZITLIK BAĞLAÇLARI", "score": 62 } ],
  "totalUnits": 15,
  "items": [ {
    "itemId": "i1", "type": "FILL_BLANK", "template": "VOCAB_CLOZE", "reason": "DUE",
    "skillLabel": "…", "instruction": "Boşluğa uygun kelimeyi seçin.",
    "prompt": "Many people are _____ these diets for health reasons.", "hint": null,
    "options": [ { "optionId": "o1", "text": "adopt" }, … 5 total ],
    "left": null, "right": null, "unitCount": 1, "answered": false, "feedback": null } ] }
```
`type` ∈ `MULTIPLE_CHOICE | FILL_BLANK | MATCHING | EXAM`. For `MATCHING`: `options=null`, `left`/`right` =
`[{id,text}]` (ids `l1..`, `r1..`, independently shuffled), `unitCount` = number of pairs. For `EXAM`: 5 options with
`optionId` `A..E` in printed order, `prompt` = `promptText`. **No field of this DTO reveals the answer**: option ids
are opaque (`o1..o5`), never entity ids. `focusSkills` = up to 3 skills used by the weak slots (labels via `SkillCatalog.labels`).

### 2.2 `POST /api/adaptive/sessions/{id}/answers`
Request `{ "answers": [ { "itemId": "i1", "selectedOptionId": "o3", "pairs": null } ] }`
(`pairs: [{leftId,rightId}]` for MATCHING; must cover every left id exactly once). One or many items per call —
the UI sends one at a time to show immediate feedback. Response:
```json
{ "feedback": [ { "itemId": "i1", "correct": false, "correctOptionId": "o2",
     "pairResults": null, "correctPairs": null,
     "explanation": { "term": "adopt", "meaning": "benimsemek", "example": "Many people are adopting these diets…",
                      "chosenTerm": "adapt", "chosenMeaning": "uyum sağlamak", "note": null } } ],
  "answeredItems": 1, "totalItems": 12, "correctUnits": 0, "answeredUnits": 1, "totalUnits": 15, "completed": false }
```
EXAM `explanation`: `note` = `QuizQuestion.explanation`, `meaning` = `turkishTranslation`, `term` = correct option text.
MATCHING: `pairResults: [{leftId, correct}]`, `correctPairs: [{leftId,rightId}]`, `correct` = all pairs right.

Errors: session not found **or owned by another user** → 404 (`ResourceNotFoundException`); expired, unknown `itemId`,
item already answered, option id not issued for that item, malformed pairs → 400 (`BadRequestException`).
All-or-nothing per request (validate everything first, then grade).

### 2.3 `GET /api/adaptive/sessions/{id}` → same `AdaptiveSessionDto` with `answered`/`feedback` filled (resume after reload).
### 2.4 `GET /api/adaptive/summary`
```json
{ "dueToday": 18, "backlog": 143, "reviewedToday": 6, "dailyCap": 40, "newAvailable": 870,
  "focusSkills": [ … as above, top 3 … ] }
```
`backlog` = number of due concept rows (any kind, `attempts>0`, `dueAt ≤ now`); `dueToday = min(backlog, dailyCap − reviewedToday)`, floor 0.

### 2.5 Grading (server-side only)
`AdaptiveSessionServiceImpl.answer(userId, sessionId, request)`, `@Transactional`:
1. `ExerciseSessionService.loadOpen(userId, id, "ADAPTIVE")` (owner, purpose, not expired; `@Version` protects double submit).
2. For each answer find the `IssuedItem` in the stored payload; grade against stored `correctOptionId` / `pairs`.
3. Build `ItemOutcome`s **from the payload, never from the request**:
   - concept MC / cloze: `new ItemOutcome(conceptKey, List.of(skillKey), new ConceptRef(conceptKey, skillKey), correct, chosen, optionText)`
     where `chosen` = `ConceptRef` of the selected `IssuedOption` if wrong and it carries a `conceptKey`, else `null`
     (group/function options carry none). `itemRef == conceptKey`, same convention as existing producers, so
     `recentlySeenItemRefs` works across screens.
   - matching: one outcome per pair; wrong pair → `chosen` = concept of the selected right item (if any).
   - exam: load `QuizQuestion`; `QuizAnswerServiceImpl.outcomesFor(setKind, question, letter, correct, skillKeys)` —
     identical evidence (incl. `form:`/`mword:` concepts and confusions) to the "Çıkmış Sorular" screen.
4. `answerPublisher.publish(userId, AnswerSource.ADAPTIVE, type, outcomes)` — one call per `ExerciseType` present
   (`MULTIPLE_CHOICE`, `FILL_BLANK`, `MATCHING`; `null` for exam). `AnswerAnalyzer` then updates weakness, confusion and SRS.
5. Mark items (`answeredAt`, `correct`, `selected`), update counters, set `completedAt` when all answered, save.

## 3. Selection algorithm (`SessionPlanner`)

Signature: `List<PlannedUnit> plan(Long userId, int size, Instant now, Random rng, int dueBudget)`.
Deterministic for fixed inputs + seed: iterate candidates in sorted key order, use only the passed `rng`.

### 3.1 Constants (`AdaptiveParams`)
```
DEFAULT_SIZE 15, MIN_SIZE 5, MAX_SIZE 30
SHARE_WEAK 0.25, SHARE_NEW 0.15, SHARE_EXAM 0.20            (due takes the rest ≈ 0.40)
ALPHA 2.0            sharpening exponent          EPS 0.05     weight floor
ETA 0.10             uniform exploration mix      MAX_PER_SKILL 3
WEAK_SKILL_POOL 12, WEAK_MIN_ATTEMPTS 3 (= WeaknessParams.MIN_ATTEMPTS), WEAK_MIN 0.25 (= OK_THRESHOLD)
DAILY_REVIEW_CAP 40  RECENT_CONCEPT 12h  RECENT_EXAM 30d  SESSION_TTL 2h
ZONE Europe/Istanbul (day boundary for the daily cap)
```

### 3.2 Quotas
```
qExam = round(SHARE_EXAM·N)   qNew = round(SHARE_NEW·N)   qWeak = round(SHARE_WEAK·N)
qDue  = min(N − qExam − qNew − qWeak, dueBudget)          dueBudget = max(0, DAILY_REVIEW_CAP − reviewedToday)
```
N=15 → due 6, weak 4, new 2, exam 3. Buckets are filled in the order due → weak → new → exam; a bucket's shortfall is
added to the next one's quota (exam's shortfall goes back to new, then to weak with the `WEAK_MIN` filter dropped, then
to uniformly random renderable concepts). Cold start (no history): due 0 and weak 0 → new ≈ 12, exam 3.

Global exclusions for concept units: already in this session; same normalised term as a unit already in the session;
not renderable (no template of §4 applies); for WEAK/NEW also `conceptKey ∈ recentlySeenItemRefs(now − 12h)`.
Exam units: exclude `quizq:{id}#*` seen in the last 30 days (if that empties the pool, allow them).

Weighted pick: `weight(x) = (EPS + x)^ALPHA`. Sampling k without replacement = Efraimidis–Spirakis:
`key_i = rng.nextDouble()^(1/weight_i)`, take the k largest (`WeightedSampler.sample(items, weightFn, k, rng)`).

### 3.3 Due bucket (spaced repetition; findings b + c)
Candidates: `conceptStates` rows with `attempts > 0 && dueAt != null && dueAt ≤ now` (collateral-only rows excluded).
Per kind:

| kind | unit |
|---|---|
| `vocab`, `conj`, `modal` | concept unit if `ContentIndex.byConceptKey` has it (missing row → skip) |
| `form:{code}` | exam unit: a question from `examByForm[code]` not seen in 30 d (random by `rng`); none → skip |
| `mword:{w}` | exam unit from `examByModalWord[w]`, same rule |

A correct answer to that question yields an outcome with the same `form:`/`mword:` concept (via `outcomesFor`), so the
analyzer reschedules it — no special state handling. Skipped rows simply stay due; they never block others because
the planner ranks the whole due list, not a top-N page.

Priority (higher first; ties by `conceptKey`):
```
overdueDays = (now − dueAt) in days
rel         = min(overdueDays / max(intervalDays, 1), 3) / 3          // relative lateness, 0..1
priority    = 0.50·rel + 0.35·weakness + 0.15·min(lapses, 5)/5
```
Take the top `qDue`, at most `MAX_PER_SKILL` per `skillKey`.

**Backlog control (finding b)** — three layers:
1. *One-time re-stagger in V9* (§8): legacy rows are spread at 20 per day per user, weakest first, starting today.
2. *Daily cap*: `dueBudget` limits review units per local day to 40 across sessions (`ExerciseSession.reviewCount`
   summed for today's ADAPTIVE sessions). Beyond the cap sessions consist of weak/new/exam items.
3. *Ordering*: with any backlog (e.g. a user returning after weeks) the priority formula serves short-interval,
   weak, often-lapsed concepts first; `GET /summary` reports `dueToday` (capped) separately from `backlog`.

### 3.4 Weak bucket (weighted by skill weakness)
```
S    = topWeakSkills(userId, WEAK_SKILL_POOL, WEAK_MIN_ATTEMPTS) ∩ supportedSkills, weakness ≥ WEAK_MIN
p(s) = (1 − ETA) · weight(weakness_s) / Σ_S weight  +  ETA / |S|
```
Repeat `qWeak` times: draw `s` by `p` (skills that reached `MAX_PER_SKILL` or have no candidate left are removed and
`p` renormalised), then draw one unit inside `s`:
- `vocab.passage.*`, `conj.cat.*`, `modal.cat.*`: concepts of that skill, weight `weight(weakness_c)` with
  `weakness_c` from `conceptStates` or the prior `0.30` if unseen.
- `grammar.*`, `exam.*`: questions in `examBySkill[s]`, uniform.
With ALPHA=2 a skill at 0.60 is drawn ≈ 4.2× as often as one at 0.30; ETA keeps every listed skill reachable.

### 3.5 New bucket
"Unseen" = no state row, or a row with `attempts == 0`. Collateral-only rows (`attempts == 0`, row exists — the user
picked this concept as a wrong answer but was never asked it) come **first**, ordered by weakness desc. Then per unit
draw a kind with fixed weights vocab 0.6 / conj 0.2 / modal 0.2 (kinds with nothing unseen removed) and take:
- vocab: the next unseen word (by `order`) of the *frontier passage* = lowest `passageOrder` that still has unseen words;
- conj / modal: category drawn with `weight(skillWeights[cat])`, then its first unseen entry by `order`.

### 3.6 Exam bucket
Arms = the six set kinds. Arm weight = `weight(skillWeights[exam.{kind}])`; for GRAMMAR use the mean of
`skillWeights` over the grammar leaf keys present in `examBySkill` (unseen → prior 0.30). Draw an arm, then a question:
uniform for exam kinds; for GRAMMAR weighted by `weight(mean skillWeights of the question's skillKeys)`.

### 3.7 Final order
Seeded shuffle of all units, then matching folding (§4.5) and rendering. Units that fail rendering are replaced by the
next candidate of the same bucket (planner exposes `Optional<PlannedUnit> replacement(Reason)`; give up after 3 tries).

## 4. Template engine (rule-based generation)

`IssuedItem TemplateEngine.render(PlannedUnit u, Long userId, String itemId, Random rng)`; exam units are copied
as-is (`EXAM_QUESTION`). Every other item is **built at request time** from content rows + the user's confusion data:
prompt, blank position, option set and order are all generated, never stored content replayed.

### 4.1 Templates

| Code | Kind | Type | Prompt | Options show | Applicable when |
|---|---|---|---|---|---|
| `VOCAB_MC_MEANING` | vocab | MC | `term` | meanings | meaning non-blank |
| `VOCAB_MC_TERM` | vocab | MC | `“{meaning}” anlamına gelen kelime hangisidir?` | terms | meaning non-blank |
| `VOCAB_CLOZE` | vocab | FILL_BLANK | sentence with `_____` | terms (dictionary form) | a sentence blanks cleanly (§4.3) |
| `CONJ_MC_MEANING` | conj | MC | `term` | meanings | meaning non-blank |
| `CONJ_MC_GROUP` | conj | MC | `“{term}” hangi bağlaç grubuna aittir?` | group names | ≥ 5 groups |
| `CONJ_MC_TERM` | conj | MC | `“{meaning}” anlamını veren bağlaç hangisidir?` | terms | meaning non-blank |
| `CONJ_CLOZE` | conj | FILL_BLANK | example with `_____` (one per part) | terms | example blanks cleanly |
| `MODAL_MC_MEANING` | modal | MC | `term` | meanings | always |
| `MODAL_MC_FUNCTION` | modal | MC | `“{term}” hangi işlevi ifade eder?` | function names | always |
| `MODAL_CLOZE` | modal | FILL_BLANK | example with head blanked; `hint` = `İpucu: {meaning}` | modal heads | `ModalPattern` matches |
| `MATCH_TERM_MEANING` | any one kind | MATCHING | — | left terms / right meanings | 4–5 foldable units (§4.5) |
| `MATCH_CONJ_GROUP` | conj | MATCHING | — | left terms / right groups | 4–5 units with distinct groups |
| `EXAM_QUESTION` | exam | EXAM | `promptText` | A–E | always |

Turkish `instruction` per type: MC `Doğru seçeneği işaretleyin.`; cloze `Boşluğa uygun seçeneği işaretleyin.` plus
` (Seçenekler kelimenin yalın halidir.)` when the blanked surface form differs from the term; matching
`Soldaki ifadeleri sağdaki karşılıklarıyla eşleştirin.`; exam `Çıkmış soru — doğru seçeneği işaretleyin.`

### 4.2 Template ladder (difficulty follows the SRS stage)
`stage = min(reps, 2)` (NEW → 0); with probability 0.25 (`rng`) bump `stage` by 1 (cap 2) for variety.

| kind | stage 0 (recognise) | stage 1 (recall / classify) | stage 2 (use in context) |
|---|---|---|---|
| vocab | `VOCAB_MC_MEANING` | `VOCAB_MC_TERM` | `VOCAB_CLOZE` |
| conj | `CONJ_MC_MEANING` | `CONJ_MC_GROUP` | `CONJ_CLOZE` |
| modal | `MODAL_MC_MEANING` | `MODAL_MC_FUNCTION` | `MODAL_CLOZE` |

If the chosen template is not applicable or its output fails validation (§4.6), try the lower stages, then the
remaining templates of the kind (`CONJ_MC_TERM` included) in table order. A concept is *renderable* if any succeeds.

### 4.3 Blanks (`BlankMaker`, pure)
`Optional<Cloze> blank(String sentence, String term)`, `record Cloze(String text, String surface, boolean inflected)`; `BLANK = "_____"`.

1. Clean the term: take the text before the first `/` (same rule as `ExerciseSupport.primaryTerm`), drop `(...)`,
   collapse spaces. Split into *parts* on `...` or `…` (`not only ... but also` → 2 parts).
2. For each part build a regex, tried in this order: **exact** `\b{quoted part}\b`, then **inflected**.
   Inflected: choose the inflectable token — the first token if the last token is in
   `PARTICLES = {in,on,of,for,to,with,at,by,from,up,out,off,into,over,about,down,away,upon,against,through}`
   (phrasal verb: `intervene in` → `intervened in`), otherwise the last token. Other tokens are literal, joined by `\s+`.
   For inflectable token `t` (only if `t.length() ≥ 3`):
   ```
   t(?:s|es|d|ed|ing)?  |  t[-1 if ends with 'e'](?:ing|ed)  |  t[-1 if ends with 'y']i(?:es|ed)  |  t + lastChar (?:ed|ing)   // stop→stopped
   ```
   wrapped in `\b…\b`, `CASE_INSENSITIVE`. Irregular forms are deliberately unsupported (→ fallback template).
3. Parts must match in order, non-overlapping. Each part must match **exactly once**; if it matches more than once the
   sentence is rejected (ambiguous / leaks the answer).
4. Reject if the character adjacent to a blank (ignoring spaces) is `/` (`in/by contrast`, `as a result / as a consequent`).
5. Replace each match with `BLANK`; `surface` = matched texts joined by ` ... `.

Sentence sources per kind (first that blanks cleanly and validates, order chosen by `rng`):
- vocab: `{exampleSentence}` ∪ corpus sentences containing the term (prefilter with `toLowerCase().contains(firstToken stem)`);
  the corpus gives contexts the learner has not seen attached to this word — the "new item" case.
- conj / modal: `exampleSentence` only (corpus matches are unsafe for function words such as `so`, `for`, `as`).

`ModalPattern` (pure): `Optional<Cloze> blank(String sentence, String term)` and `String head(String term)`.
Tokenise the term after dropping `(...)` and `+`; map tokens:
`be` → `(?:am|is|are|was|were|be|been|being|'m|'s|'re)(?:\s+not)?`, `get` → `(?:get|gets|getting|got)`,
`prefer` → `prefers?`, `was/were` → `(?:was|were)`; `V1|V2|V3|Ving|someone` are **placeholders**; everything else literal.
The *head* is the run of non-placeholder tokens before the first placeholder (`must have V3` → `must have`;
`be used to + Ving` → `be used to`; `would rather + V1` → `would rather`; `managed to` → `managed to`). The regex
is the head tokens joined by `\s+` in `\b…\b`; it must match exactly once; that span is blanked, the verb stays visible:
`She _____ studying for her exams …` (answer option text `must be`). Option text of every modal = `head(term)`.
A term whose first token is a placeholder (`prefer Ving to Ving` is fine; none start with one today) → not applicable.

### 4.4 Option-side rules
`TextNorm`: `norm(s)` = lower-case (`Locale.ROOT`), trim, collapse spaces, strip leading/trailing punctuation and
`…`/`...`; `glosses(meaning)` = `norm` of each piece of `meaning.split("[,;/]")`, non-empty;
`isVerbGloss(meaning)` = first gloss ends with `mek` or `mak` (Turkish infinitive — a free part-of-speech signal);
`editDistance(a,b)` (Levenshtein, early exit > 2).

### 4.5 Matching fold
After planning, among concept units whose ladder result would be a stage-0 template: if one kind has ≥ 4, fold
`min(count, 5)` of them (vocab preferred, then conj, then modal) into one `MATCH_TERM_MEANING` item. Independently, if
≥ 4 conj units are at stage 1 with pairwise distinct `group`, fold up to 5 into `MATCH_CONJ_GROUP`. At most one item of
each matching template per session. Pairs keep their own `conceptKey`/`skillKey`/`reason` (a pair = one unit, one outcome).
Pair admission: left texts pairwise distinct by `norm`; right `glosses` pairwise disjoint (else that unit stays a single MC).

### 4.6 Validation (`TemplateValidator.validate(IssuedItem) → List<String>` problems; empty = valid)
1. `prompt` non-blank, ≤ 600 chars. Cloze: contains `BLANK` exactly once per part and does **not** contain the
   surface form, the term, or any option text of the answer as a whole word elsewhere.
2. Choice items: exactly `OPTION_COUNT = 5` options; option ids unique; exactly one equals `correctOptionId`.
3. Option texts non-blank and pairwise distinct by `norm`.
4. No distractor is *equivalent* to the answer: same `norm(term)`; or `glosses` intersect (for every template whose
   options are terms or meanings — a synonym would be a second correct answer, e.g. `although` / `even though`).
   `MODAL_MC_FUNCTION`/`CONJ_MC_GROUP`: no distractor group that contains an entry with the answer's `norm(term)`.
5. Matching: 4–5 pairs, rules of §4.5.
6. Exam: 5 non-blank options, `correctOption` ∈ A–E.
Invalid output is never sent: ladder fallback → replacement unit. Log at `debug` with template code and problems.

### 4.7 Determinism
- Session seed: `SecureRandom().nextLong()` unless the package-visible overload
  `create(userId, size, seed, now)` is used (tests); stored in `exercise_session.seed`.
- Planner uses `new Random(seed)`; item `k` uses `new Random(seed * 31 + k)`. No `ThreadLocalRandom`,
  no `Collections.shuffle(list)` without an rng, no `Instant.now()` (use the injected `Clock`) anywhere in `adaptive`.
- Iteration over maps/sets always in sorted key order before sampling.

## 5. Distractors (`DistractorSelector`)

`List<Candidate> pick(Long userId, String answerKey, Side side, int count, Random rng)`,
`enum Side { MEANING, TERM, MODAL_HEAD, GROUP }`, `record Candidate(String conceptKey, String skillKey, String text, Tier tier)`.

**Option count: 5 (answer + 4 distractors).** Reasons: YDS/YÖKDİL questions have five options A–E, so generated items
train the real format and share one UI with the past-exam items; guess rate drops from 25 % to 20 %; four slots leave
room for both the user's personal confusers and neutral siblings. Pools (936/159/73) always suffice; if fewer than 4
distractors survive, the template fails (§4.2 fallback) — never a short option list.

Tiers, filled in order until 4 are chosen; every candidate must pass `acceptable` (§4.6 rules 3–4 against the answer
and the already chosen ones) and be of the answer's kind and present in `ContentIndex`:

| Tier | Source | Limit |
|---|---|---|
| 1 `CONFUSED` | `confusedConceptsFor(userId, answerKey, 6)`, strongest first, `strength ≥ 0.2` | `MAX_CONFUSED = 2` |
| 2 `WEAK_SIBLING` | same `skillKey` as the answer, `attempts > 0` and `weakness ≥ 0.30` (answered wrong before), weakness desc (from `conceptStates`) | fills up to 3 total |
| 3 `SIMILAR` | same kind, any skill; score = `2·[same isVerbGloss] + 1·[common prefix ≥ 3 or editDistance ≤ 2 on norm(term)] + rng.nextDouble()`, desc; same-skill candidates first | until 4 |
| 4 `RANDOM` | same kind, seeded shuffle | until 4 |

- The cap of 2 confusers keeps the item answerable and avoids an identical option set on every review, while still
  guaranteeing that known confusion pairs meet again (requirement 3). Tier 2 adds concepts the user got wrong before.
- `Side.GROUP`: candidates are group/function names: first the groups of tier-1 confusers, then seeded-random groups;
  `conceptKey = null` (a wrong pick records no confusion).
- `Side.MODAL_HEAD`: text = `ModalPattern.head(term)`; distinct-by-`norm` removes `could have` twins.
- Tier-3 for conj/modal: only the `rng` term applies (no POS/orthography signal); validation rule 4 already forces a
  different meaning, i.e. a different function, so cloze items have a single defensible answer.
- Final order: seeded shuffle of the 5 options, then ids `o1..o5` assigned by position.
- One `confusedConceptsFor` query per concept item (≤ 30 per session) is acceptable.

## 6. Session storage (`exercise/session`)

```java
@Entity @Table(name = "exercise_session")
class ExerciseSession { @Id UUID id; Long userId; String purpose; long seed;
  @Column(columnDefinition = "TEXT") String payload; int itemCount; int unitCount; int reviewCount;
  int answeredCount; int correctCount; Instant createdAt; Instant expiresAt; Instant completedAt; @Version long version; }
```
`IssuedItem`: `itemId, type, template, reason, conceptKey, skillKey, quizQuestionId, instruction, prompt, hint,
skillLabel, correctOptionId, List<IssuedOption> options, List<IssuedPair> pairs, answeredAt, correct, selected`.
`IssuedOption`: `optionId, text, conceptKey, skillKey`. `IssuedPair`: `leftId, leftText, rightId, rightText,
conceptKey, skillKey, reason, correct`. `SessionPayload`: `List<IssuedItem> items`. (De)serialised with the
injected `tools.jackson.databind.ObjectMapper`.

`ExerciseSessionService`:
- `ExerciseSession create(Long userId, String purpose, long seed, SessionPayload p, Duration ttl, int unitCount, int reviewCount)`
  — also deletes this user's rows with `expiresAt < now − 1 day` (lazy purge, no scheduler).
- `ExerciseSession loadOpen(Long userId, UUID id, String purpose)` — missing / other user / other purpose →
  `ResourceNotFoundException`; `expiresAt < now` → `BadRequestException("Oturumun süresi doldu")`.
- `SessionPayload read(ExerciseSession)`, `void write(ExerciseSession, SessionPayload)`.
- `int reviewedToday(Long userId, Instant startOfDay)` — `sum(reviewCount)` of purpose `ADAPTIVE` since `startOfDay`.

DB over memory: survives restarts, works with more than one instance, gives an audit trail, and makes one-shot /
ownership checks transactional. Rows are small (≤ ~15 KB JSON).

## 7. Finding (a): category quizzes on server-issued sessions

Affected: `ConjunctionCategoryQuiz*`, `ModalCategoryQuiz*`, `ModalTranslationQuiz*` (all three use id-equality).

Backend:
1. `ExerciseDto` gains a 5th nullable component `String sessionId`; `ExerciseSubmissionDto` gains a 4th nullable
   `String sessionId`. Keep source compatibility with a secondary constructor on each record (old arity → `null`),
   so the ~20 existing call sites (main + tests) compile unchanged.
2. `IssuedQuizSupport` (`@Component`, `exercise/categoryquiz`):
   - `ExerciseDto issue(Long userId, AnswerSource purpose, ExerciseDto generated)`: for item *k* (1-based) store
     `IssuedItem{itemId:"q"+k, correctOptionId: generated.itemId, options: ids+texts}` and return the DTO with item
     ids rewritten to `q1..qn` and `sessionId` set. The client no longer receives the correct entry id as `itemId`
     (the old shape leaked the answer). TTL 2 h, `purpose = purpose.name()`.
   - `Graded grade(Long userId, AnswerSource purpose, ExerciseSubmissionDto s)`: `sessionId` null/unparsable →
     400; `loadOpen`; already completed → 400 (`"Bu test zaten gönderildi"`). For each **issued** item with an answer
     (last answer wins): the selected id must be one of that item's issued option ids (else 400);
     `correct = selected.equals(correctOptionId)`. Answers for unknown item ids are ignored. Mark completed (one-shot).
     Returns `record Graded(ExerciseResultDto result, List<GradedItem> items)`,
     `record GradedItem(String itemId, Long expectedEntryId, Long selectedEntryId, boolean correct)`;
     `ExerciseItemResultDto(itemId = "qk", correct, correctOptionId = expected entry id)` — unchanged shape for the UI.
3. Services: `generate(Long userId, int count)` (clamp `count` to 1..30) → `issuedQuizSupport.issue(...)`;
   `submit` → `grade(...)`, then load entries by the ids in `GradedItem`s and build outcomes with
   `CategoryQuizOutcomes.build(List<GradedItem>, Map<Long,T>, refFor)` (rewritten to take graded items; expected
   concept = what the server asked, chosen = an option the server offered). Controllers pass
   `@AuthenticationPrincipal` to `GET` too. Remove `grade(...)` from `CategoryQuizGenerator`/`ModalCategoryQuizGenerator`.
4. Tests to update: `ConjunctionCategoryQuizServiceImplTest`, `CategoryQuizGeneratorTest` (grade tests move), and
   `ErrorAnalysisIntegrationTest` step 1 (it derives the wrong option from `itemId`; now read the answer key from
   `ExerciseSessionRepository` and send `sessionId`).

Frontend (minimal): `CategoryQuizDto.sessionId: string`; `ExerciseSubmissionDto.sessionId?: string`;
`MultipleChoiceQuizGame` and `CategoryQuizGame` add `sessionId: quiz.sessionId` to the submit body and set
`staleTime: Infinity, gcTime: 0, refetchOnWindowFocus: false` on the quiz query (a refetch would issue a new session
under the user's hands). No other UI change: item ids are just keys.

Out of scope (noted): per-passage / per-category games (`ExerciseServiceImpl`, `ConjunctionExerciseServiceImpl`) still
use id-equality within one passage/category; they can move to `IssuedQuizSupport` later with the same two calls.

## 8. Migration `V9__adaptive_sessions.sql`

```sql
-- Aşama 3: sunucu tarafında saklanan soru oturumları + eski tekrar yığınının günlere yayılması.
CREATE TABLE exercise_session (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    purpose VARCHAR(40) NOT NULL,
    seed BIGINT NOT NULL,
    payload TEXT NOT NULL,
    item_count INT NOT NULL,
    unit_count INT NOT NULL,
    review_count INT NOT NULL DEFAULT 0,
    answered_count INT NOT NULL DEFAULT 0,
    correct_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    completed_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_exercise_session_user ON exercise_session(user_id, purpose, created_at);

-- Finding (b): V8 carried old mastery rows over with due_at = last_practiced_at, so all are overdue at once.
-- Legacy rows are exactly: answered, never scheduled since (reps = 0, lapses = 0, interval_days = 0).
-- Spread them 20 per user per day, weakest first, starting now.
UPDATE user_concept_state s
SET due_at = CURRENT_TIMESTAMP + (r.slot * INTERVAL '1 day')
FROM (SELECT id,
             (ROW_NUMBER() OVER (PARTITION BY user_id
                                 ORDER BY weakness_score DESC, last_seen_at ASC NULLS FIRST, id) - 1) / 20 AS slot
      FROM user_concept_state
      WHERE attempts > 0 AND reps = 0 AND lapses = 0 AND interval_days = 0) r
WHERE s.id = r.id;
```
`word_mastery` / `conjunction_mastery` are left alone (no entity maps them; dropping is a separate, later decision).
Column names follow the default naming strategy (`userId` → `user_id`, …) so `ddl-auto: validate` passes.
`application.yaml`: `app.modules.adaptive.enabled: true`.

## 9. Frontend

Files:
```
src/core/modules.ts                       + { id: "adaptive", label: "Kişisel Çalışma", path: "/practice", stage: 3, enabled: true, requiresAuth: true }
src/app/practice/page.tsx                 useRequireAuth + <StudySession/>
src/features/adaptive/types.ts            DTOs of §2
src/features/adaptive/api.ts              getAdaptiveSummary, createSession(size), getSession(id), answerItem(sessionId, answer)
src/features/adaptive/components/StudySession.tsx     state machine: intro → running → summary
src/features/adaptive/components/ChoiceItem.tsx       MULTIPLE_CHOICE / FILL_BLANK / EXAM (vertical A–E list)
src/features/adaptive/components/MatchItem.tsx        tap-left-then-right pairing (logic modelled on games/MatchingGame.tsx)
src/features/adaptive/components/FeedbackCard.tsx     correct/incorrect + explanation
src/features/adaptive/components/SessionSummary.tsx
src/features/adaptive/README.md           replace the "henüz boş" text
src/features/analysis/components/WeaknessPanel.tsx    + link button "Zayıf konularını çalış →" to /practice
```
Behaviour (all text Turkish):
- **Intro**: title `Kişisel Çalışma`; from `/summary`: `Bugün tekrar edilecek: {dueToday}` (+ `Birikmiş: {backlog}` if
  larger), `Odak konuların: …` (focusSkills labels with score), `Yeni öğrenilecek: {newAvailable}`; size chips
  `10 / 15 / 20`; button `Çalışmaya Başla` → `createSession`.
- **Running**: one item at a time; progress bar `{answeredUnits}/{totalUnits}`; reason badge
  (`DUE` → `Tekrar`, `WEAK` → `Zayıf konu`, `NEW` → `Yeni`, `EXAM` → `Çıkmış soru`) + `skillLabel`; `instruction`,
  `prompt` (render `_____` and `----` as a styled gap), optional `hint`; pick option → `Kontrol Et` → `answerItem`
  (mutation; buttons disabled while pending) → `FeedbackCard`: green `Doğru!` / red `Yanlış`, correct option highlighted,
  `{term} = {meaning}`, example sentence, and when `chosenTerm` is set: `Karıştırdığın: {chosenTerm} = {chosenMeaning}`;
  exam: translation + `note`. Button `Sonraki` / on the last item `Sonuçları Gör`.
- **Summary**: `{correctUnits}/{totalUnits} doğru (%…)`, breakdown per reason, list of missed items with the correct
  answer, buttons `Yeni Oturum` and `Panele Dön`. On finish invalidate `["adaptive","summary"]`, `["analysis"]`,
  `["progress","me"]`.
- Session id kept in component state and in `sessionStorage` (`adaptive.sessionId`); on mount, if present, `getSession`
  resumes at the first unanswered item; a 404/400 clears it and shows the intro.
- Errors: 400 with expiry message → toast-style banner `Oturumun süresi doldu` + back to intro.

## 10. Tests

Unit (JUnit 5 + AssertJ, Mockito where services are mocked; all with fixed seeds and `Clock.fixed`):

| Test class | Cases |
|---|---|
| `WeightedSamplerTest` | same seed → same sample; no duplicates; k > n returns n; over 10 000 draws frequency ratio of weights 0.6 vs 0.3 is 4.2 ± 0.5; ETA mix keeps a zero-weight skill reachable |
| `SessionPlannerTest` | N=15 quotas 6/4/2/3; cold start → only NEW+EXAM; due shortfall flows to weak, weak to new; `dueBudget=0` → no DUE units; `MAX_PER_SKILL`; no duplicate concept or normalised term; recently seen concept excluded from WEAK/NEW; `form:past_perfect` due → exam unit whose `formCodes` contain it; `mword:must` likewise; unmapped form skipped; collateral-only row never DUE but first in NEW; due priority ordering (overdue/interval, weakness, lapses); same seed → identical plan |
| `BlankMakerTest` | exact; `adopt`→`adopting`; `translate`→`translated`; `encourage`→`encourages`; `study`→`studies`; `stop`→`stopped`; phrasal `intervene in`→`intervened in`; `irrespective of` exact; two occurrences → empty; no occurrence → empty; `in/by contrast` rejected; `not only ... but also` gives two blanks; blank at sentence start (case-insensitive) |
| `ModalPatternTest` | `must have V3`; `be able to` on "She is able to…"; `was/were able to`; `can't be Ving`; `would rather + V1 (than V1)`; `be used to + Ving`; `head()` values; no match → empty |
| `TextNormTest` | `glosses("olgu, olay")`; `isVerbGloss`; `editDistance` |
| `DistractorSelectorTest` | exactly 4; never the answer; confusers first and at most 2; weak same-skill siblings next; synonym (overlapping gloss) rejected; duplicate term from another passage rejected; texts distinct; GROUP side has null concept keys; deterministic per seed; tiny pool → fewer than 4 returned (caller fails template) |
| `TemplateEngineTest` | each template renders a valid item on fixture content; ladder: reps 0/1/2 → expected template; cloze not blankable → falls back to `VOCAB_MC_TERM`; conj with empty meaning → `CONJ_MC_GROUP`; cloze text never contains the answer; 5 options, one correct; matching fold produces 4–5 pairs with disjoint glosses |
| `TemplateValidatorTest` | one failing case per rule of §4.6 |
| `AdaptiveSessionServiceImplTest` | response DTO has no answer data; grading uses stored key (client cannot change expected concept); wrong choice publishes `chosen` = option's concept, source `ADAPTIVE`; correct publishes `chosen=null`; exam item delegates to `outcomesFor`; matching → one outcome per pair; already answered → 400; unknown item / foreign option id → 400; expired → 400; other user's session → 404; `completedAt` set after last item |
| `IssuedQuizSupportTest` | item ids rewritten to `q1..`; forged item id ignored; option not issued → 400; missing `sessionId` → 400; second submit → 400; other user → 404; outcomes use the server's expected entry |
| `ExerciseSessionServiceTest` | JSON round trip of payload; purge of old rows; `reviewedToday` sum |

Spring tests (`@SpringBootTest @ActiveProfiles("test")`, real seed data):
- `TemplateCoverageTest`: build `ContentIndex`; assert ≥ 99 % of vocab, 100 % of conj and modal concepts are
  renderable; ≥ 700 vocab words, ≥ 80 conj and ≥ 55 modals produce a valid cloze; every item rendered for all concepts
  with seeds 1–3 passes `TemplateValidator` (catches bad content early). Thresholds may be lowered only with a recorded reason.
- `AdaptiveSessionIntegrationTest` (MockMvc, `@Primary` mutable `Clock`): register → `POST /sessions {size:10}` →
  200, 10 units, plan has only `fresh`+`exam`, body contains no entity ids as option ids → read answer key from
  `ExerciseSessionRepository`; answer one vocab item wrong with a chosen distractor *D*, the rest correctly → feedback
  matches, `completed=true` → `GET /api/analysis/concepts/weak` contains the missed concept, `/confusions` contains
  (missed, D) → advance clock 11 min → new session: the missed concept is present with reason `DUE` and *D* is among
  its options → `GET /summary` shows `reviewedToday ≥ 1`. Also: forged category-quiz submit (valid session, option id
  from outside) → 400 and nothing new in `answer_log`.

## 11. Acceptance criteria

1. `Kişisel Çalışma` appears in the menu; a full session can be completed on a fresh account and on one with history.
2. No response before grading contains the correct answer or content entity ids as option ids (adaptive **and** the
   three category quizzes); grading ignores any client claim about what was asked.
3. Answers appear in the Stage 2 panel (weak skills, weak concepts, confusions) with source `ADAPTIVE`.
4. A concept answered wrong returns as `DUE` after 10 minutes; one answered right and due moves to 1 d → 3 d → ×ease.
5. With a seeded history, skills with higher weakness receive measurably more WEAK slots (sampler test) and at least
   one option of a re-asked concept is a concept the user previously confused with it, when such a pair exists.
6. Cloze and matching items are generated at request time, pass validation, and differ across seeds
   (different sentence / distractors / order).
7. After V9, no user has more than 20 legacy rows due on any single day; per day at most 40 review units are served.
8. `form:` / `mword:` due concepts are served as GRAMMAR past-exam questions; concepts without content never crash a session.
9. Same seed + same clock + same DB state → identical session payload.
10. `mvn test` green (H2); `ddl-auto: validate` passes on PostgreSQL after V9; `npm run build` and lint clean.
11. No network call to any AI service; no new runtime dependency.

## 12. Implementation order and size

| # | Step | ≈ LOC |
|---|---|---|
| 1 | V9 + `exercise/session` (entity, payload, service) + `AnswerSource.ADAPTIVE` | 250 |
| 2 | Finding (a): `IssuedQuizSupport`, 3 services/controllers, DTO constructors, test updates, 4 frontend edits | 300 |
| 3 | `WeaknessQueryService.conceptStates`, `ContentIndex`, `TextNorm`, `WeightedSampler` | 350 |
| 4 | `BlankMaker`, `ModalPattern`, `TemplateValidator`, `DistractorSelector`, `TemplateEngine` | 650 |
| 5 | `SessionPlanner`, `AdaptiveSessionServiceImpl`, controller, DTOs, yaml flag | 550 |
| 6 | Frontend page + components + registry line | 450 |
| 7 | Tests of §10 | (not counted) |

Non-goals for this stage: free-text typing items, interval fuzzing in `UserConceptState.schedule`, dropping the old
mastery tables. (Reading-comprehension items and issued sessions for the per-passage games were added in v0.1.)
