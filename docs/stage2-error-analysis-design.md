# Stage 2 — Error Analysis and Weakness Scoring: Design

Scope: one implementer, one pass, about 1–2 days. No external AI; everything is rule-based and O(1) per answer.

## 0. Decisions at a glance

| Question | Decision |
|---|---|
| How are things identified? | Two string keys. **Skill key** = dotted path in a topic tree (`conj.cat.3`, `grammar.tense.past_perfect`). **Concept key** = `kind:ref` for one concrete learnable (`vocab:412`, `conj:17`, `modal:9`, `form:past_perfect`). |
| Who computes the keys? | The **producer** (exercise module), using two tiny static helpers in `core.learning`. The analysis write path is fully generic and does no content lookups. |
| Event | `ExerciseAnsweredEvent` is generalised in place (2 existing producers, 1 listener). 5 new producers. |
| Tables | 4 new: `answer_log`, `user_skill_state`, `user_concept_state`, `user_confusion`. Plus 2 new columns on quiz content. |
| WordMastery / ConjunctionMastery | **Folded** into `user_concept_state`. V8 copies the data; the Java classes are deleted. The old tables are left in place, unwritten, as a backup and dropped in a later migration. |
| Score | Exponentially decayed (per observation and per day) error rate with a Beta prior. Stored as 0–1 `weakness_score`; shown as 0–100. |
| Past-exam grammar tags | Server-side port of `classifyForm` / `matchModal` / `splitBlanks` from `grammarPatternHint.ts` only. The context-cue engine (and so the `reductions` topic) is not ported. |
| Other past-exam sets | Tagged by question type only (`exam.restatement` etc.), from a new `quiz_sets.kind` column. |

---

## 1. Concept taxonomy

### 1.1 Skill tree

Parents are derived from the key by cutting the last segment, so there is no tree table. `grammar.tense.past_perfect` → `grammar.tense` → `grammar`.

```
vocab
  vocab.passage.{passageId}
conj
  conj.cat.{conjunctionCategoryId}
modal
  modal.cat.{modalCategoryId}
grammar
  grammar.tense
    .simple_present .simple_past .present_continuous .past_continuous
    .present_perfect .past_perfect .present_perfect_continuous .past_perfect_continuous
    .future_simple .future_continuous .future_perfect .future_perfect_continuous
  grammar.modal
    .simple            (modal + V1 / be Ving / be V3)
    .perfect           (modal + have V3 / have been V3 / have been Ving)
  grammar.passive
  grammar.gerund_infinitive
    .gerund            (Ving, being V3, having V3, having been V3)
    .infinitive        (to V1, to be V3, to be Ving, to have V3, to have been V3)
reading
  .main_idea .detail .vocab_in_context
exam
  .sentence_completion .translation .irrelevant_sentence .paragraph_completion .restatement
```

### 1.2 Concept kinds

| Kind | Key | Home skill | Backed by |
|---|---|---|---|
| `vocab` | `vocab:{vocabularyWordId}` | `vocab.passage.{passageId}` | `vocabulary_words` |
| `conj` | `conj:{conjunctionEntryId}` | `conj.cat.{categoryId}` | `conjunction_entries` |
| `modal` | `modal:{modalEntryId}` | `modal.cat.{categoryId}` | `modal_entries` |
| `form` | `form:{formCode}` (e.g. `form:past_perfect_passive`) | base skill of the form | classifier, no table |
| `mword` | `mword:{modal}` (e.g. `mword:must`) | `grammar.modal.simple` or `.perfect` | classifier, no table |

Comprehension questions and non-grammar exam questions have a skill but **no concept** (their options are whole sentences, so there is nothing reusable to confuse).

### 1.3 Shared key helpers (new, in `core.learning`)

```java
public final class SkillKeys {
    public static String vocabPassage(Long passageId);        // "vocab.passage.12"
    public static String conjunctionCategory(Long categoryId); // "conj.cat.3"
    public static String modalCategory(Long categoryId);       // "modal.cat.7"
    public static String reading(String questionTypeName);     // "reading.main_idea"
    public static String exam(String quizSetKind);             // "exam.restatement"
    public static final String PASSIVE = "grammar.passive";
    public static List<String> ancestors(String key);          // ["grammar.tense","grammar"] for grammar.tense.past_perfect
}
public final class ConceptKeys {
    public static String vocab(Long id); public static String conjunction(Long id);
    public static String modal(Long id); public static String form(String code); public static String modalWord(String modal);
    public static String kindOf(String key);   // text before ':'
    public static Long idOf(String key);       // numeric part, or null for form/mword
}
```

### 1.4 Where tags come from, per source

| Source | Skill key(s) | Concept | Chosen (confused) concept | Tag origin |
|---|---|---|---|---|
| Passage vocab exercise (MC, fill-blank, matching, typing) | `vocab.passage.{id}` | `vocab:{itemId}` | `vocab:{selectedOptionId}` / `{rightId}`; typing: see 4.3 | Existing FK `vocabulary_words.passage_id` (the path variable) |
| Conjunction exercise | `conj.cat.{id}` | `conj:{itemId}` | `conj:{selected}` | Path variable `categoryId` |
| Conjunction category quiz | `conj.cat.{category of correct entry}` | `conj:{itemId}` | `conj:{selectedOptionId}`, home skill = its own category | `ConjunctionEntry.category` FK (load both entries by id) |
| Modal category quiz | `modal.cat.{…}` | `modal:{itemId}` | `modal:{selectedOptionId}` | `ModalEntry.category` FK |
| Modal translation quiz | `modal.cat.{…}` | `modal:{itemId}` | `modal:{selectedOptionId}` | `ModalEntry.category` FK |
| Passage comprehension | `reading.{questionType}` | none | none | Existing column `comprehension_questions.question_type` |
| Exam quiz, set 1 (grammar) | per blank, from the classifier (1.5) | `form:{code}` | `form:{code of selected option}` or `mword:{…}` | Rule classifier, run at answer time; union of the correct option's skills also stored in `quiz_questions.skill_keys` |
| Exam quiz, sets 2–6 | `exam.{kind}` | none | none | New column `quiz_sets.kind`, new seed JSON field `kind` |

Category-quiz note: the submit payload has only `itemId` (correct entry) and `selectedOptionId` (picked entry); the question polarity ("hangisi X'tir" / "hangisi X DEĞİLDİR") is not sent. That is fine: in both polarities a wrong answer means the user mis-classified **both** entries, which is exactly what the uniform "collateral" rule (section 3.3) records. A correct answer credits the correct entry's category, which is slightly off for the "DEĞİLDİR" variant; accepted.

### 1.5 Grammar classifier (server-side port)

New class `content.quiz.GrammarFormClassifier` (content tags its own content; exercise may call it). Port **only** these from `frontend/src/features/quizzes/lib/grammarPatternHint.ts`:

- `splitBlanks(optionText)` — split on `/`, strip parentheses, trim, lower-case.
- `matchModal(phrase)` with the `MODALS` list.
- `classifyForm(phrase)` — the infinitive, gerund, modal and plain-tense branches, including the `-ed` / 3rd-person `-s` / `INVARIANT_V1_V2_VERBS` fallback.

Two additions: (1) before classifying, remove the standalone tokens `not`, `never`, `n't` so that `have not been allowed` classifies as present perfect passive (the TS version misses this); (2) in the bare-verb fallback, check a small `IRREGULAR_V2` set first (about 60 common verbs: came, went, became, began, found, made, took, gave, saw, led, rose, fell, grew, held, brought, thought, built, kept, left, lost, meant, met, paid, said, sent, spent, stood, told, understood, won, wrote, knew, drew, chose, broke, spoke, arose, sought, …) and return `simple_past` — the TS version labels these simple present, which would corrupt the simple-past vs past-perfect confusion data. Do not port `findContextCue`, `TENSE_CUE_RULES`, the gerund/infinitive cue lists, `buildBlankHint`, or `topicsForPattern`'s reduction branch.

Instead of the Turkish label, return:

```java
public record FormTag(String code, String baseSkill, boolean passive, String modalWord /* nullable */) {}
public FormTag classify(String phrase);
public List<FormTag> classifyOption(String optionText);   // one per blank
```

Code → base skill table (passive codes share the base skill and set `passive = true`):

| Codes | Base skill |
|---|---|
| `to_v1`, `to_be_ving`, `to_have_v3`, `to_be_v3`*, `to_be_being_v3`*, `to_have_been_v3`* | `grammar.gerund_infinitive.infinitive` |
| `ving`, `having_v3`, `being_v3`*, `having_been_v3`* | `grammar.gerund_infinitive.gerund` |
| `modal_v1`, `modal_bare`, `modal_be_ving`, `modal_be_v3`*, `modal_be_being_v3`* | `grammar.modal.simple` |
| `modal_have_v3`, `modal_have_been_ving`, `modal_have_been_v3`* | `grammar.modal.perfect` |
| `simple_present`, `simple_present_passive`* (am/is/are V3) | `grammar.tense.simple_present` |
| `simple_past`, `simple_past_passive`* (was/were V3) | `grammar.tense.simple_past` |
| `present_continuous`, `present_continuous_passive`* | `grammar.tense.present_continuous` |
| `past_continuous`, `past_continuous_passive`* | `grammar.tense.past_continuous` |
| `present_perfect`, `present_perfect_passive`* | `grammar.tense.present_perfect` |
| `past_perfect`, `past_perfect_passive`* | `grammar.tense.past_perfect` |
| `present_perfect_continuous` / `past_perfect_continuous` / `future_perfect_continuous` | matching `grammar.tense.*` |
| `future_simple`, `future_passive`* | `grammar.tense.future_simple` |
| `future_continuous` | `grammar.tense.future_continuous` |
| `future_perfect`, `future_perfect_passive`* | `grammar.tense.future_perfect` |
| `simple_present_or_past` (V1 = V2 verbs) | `grammar.tense.simple_present` |

\* = `passive = true`.

Per-blank blame rule, used by the exam-quiz producer (4.3). For blank *i*, with `c` = tag of the correct option and `s` = tag of the selected option:

- Correct answer: credit `c.baseSkill`, plus `grammar.passive` if `c.passive`.
- Wrong answer, `c.code != s.code`: blame `c.baseSkill` if `c.baseSkill != s.baseSkill`; blame `grammar.passive` if `c.passive != s.passive`. Confusion = `form:c.code` vs `form:s.code`.
- Wrong answer, `c.code == s.code`: that blank is structurally right. Emit nothing for it, unless both have different non-null `modalWord`, in which case blame `c.baseSkill` with confusion `mword:c` vs `mword:s`.
- Wrong answer where no blank produced an outcome (classifier too coarse): blame every blank's `c.baseSkill`, no confusion.

Checked against the seed: 115 of the 117 set-1 questions have two blanks in all options; the classifier must tolerate an option with fewer blanks than the correct one (skip that blank).

---

## 2. Tables — `V8__error_analysis.sql`

Tests run on H2 with `ddl-auto: create-drop` and Flyway disabled, so the SQL only runs on PostgreSQL but is kept to the plain subset the earlier migrations use. Entities must match it because production runs `ddl-auto: validate`.

```sql
-- 1) Content tags for the past-exam quiz ---------------------------------
ALTER TABLE quiz_sets ADD COLUMN kind VARCHAR(30);
UPDATE quiz_sets SET kind = 'GRAMMAR'              WHERE order_index = 1;
UPDATE quiz_sets SET kind = 'SENTENCE_COMPLETION'  WHERE order_index = 2;
UPDATE quiz_sets SET kind = 'TRANSLATION'          WHERE order_index = 3;
UPDATE quiz_sets SET kind = 'IRRELEVANT_SENTENCE'  WHERE order_index = 4;
UPDATE quiz_sets SET kind = 'PARAGRAPH_COMPLETION' WHERE order_index = 5;
UPDATE quiz_sets SET kind = 'RESTATEMENT'          WHERE order_index = 6;

-- Comma-separated skill keys of the correct option, filled by the seeder / startup backfill.
ALTER TABLE quiz_questions ADD COLUMN skill_keys VARCHAR(255);

-- 2) Append-only answer log ----------------------------------------------
CREATE TABLE answer_log (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    answered_at TIMESTAMP NOT NULL,
    source VARCHAR(40) NOT NULL,
    exercise_type VARCHAR(30),
    item_ref VARCHAR(80) NOT NULL,
    skill_keys VARCHAR(255) NOT NULL,
    concept_key VARCHAR(80),
    correct BOOLEAN NOT NULL,
    chosen_concept_key VARCHAR(80),
    answer_text VARCHAR(255)
);
CREATE INDEX idx_answer_log_user_time ON answer_log(user_id, answered_at);
CREATE INDEX idx_answer_log_user_item ON answer_log(user_id, item_ref);

-- 3) Per-user, per-skill weakness ----------------------------------------
CREATE TABLE user_skill_state (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    skill_key VARCHAR(80) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    correct_count INT NOT NULL DEFAULT 0,
    incorrect_count INT NOT NULL DEFAULT 0,
    w_total DOUBLE PRECISION NOT NULL DEFAULT 0,
    w_wrong DOUBLE PRECISION NOT NULL DEFAULT 0,
    weakness_score DOUBLE PRECISION NOT NULL DEFAULT 0.3,
    decayed_at TIMESTAMP NOT NULL,
    last_seen_at TIMESTAMP,
    last_wrong_at TIMESTAMP,
    UNIQUE (user_id, skill_key)
);

-- 4) Per-user, per-concept state (replaces word_mastery / conjunction_mastery; carries SRS fields)
CREATE TABLE user_concept_state (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    concept_key VARCHAR(80) NOT NULL,
    kind VARCHAR(20) NOT NULL,
    skill_key VARCHAR(80) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    correct_count INT NOT NULL DEFAULT 0,
    incorrect_count INT NOT NULL DEFAULT 0,
    w_total DOUBLE PRECISION NOT NULL DEFAULT 0,
    w_wrong DOUBLE PRECISION NOT NULL DEFAULT 0,
    weakness_score DOUBLE PRECISION NOT NULL DEFAULT 0.3,
    decayed_at TIMESTAMP NOT NULL,
    last_seen_at TIMESTAMP,
    last_wrong_at TIMESTAMP,
    ease DOUBLE PRECISION NOT NULL DEFAULT 2.5,
    interval_days DOUBLE PRECISION NOT NULL DEFAULT 0,
    reps INT NOT NULL DEFAULT 0,
    lapses INT NOT NULL DEFAULT 0,
    due_at TIMESTAMP,
    UNIQUE (user_id, concept_key)
);
CREATE INDEX idx_user_concept_state_due ON user_concept_state(user_id, due_at);
CREATE INDEX idx_user_concept_state_skill ON user_concept_state(user_id, skill_key);

-- 5) Directed confusion pairs: expected X, user chose Y -------------------
CREATE TABLE user_confusion (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    expected_key VARCHAR(80) NOT NULL,
    chosen_key VARCHAR(80) NOT NULL,
    kind VARCHAR(20) NOT NULL,
    hit_count INT NOT NULL DEFAULT 0,
    weight DOUBLE PRECISION NOT NULL DEFAULT 0,
    decayed_at TIMESTAMP NOT NULL,
    last_at TIMESTAMP NOT NULL,
    UNIQUE (user_id, expected_key, chosen_key)
);
CREATE INDEX idx_user_confusion_chosen ON user_confusion(user_id, chosen_key);

-- 6) Carry over existing mastery counters ---------------------------------
INSERT INTO user_concept_state
    (user_id, concept_key, kind, skill_key, attempts, correct_count, incorrect_count,
     w_total, w_wrong, weakness_score, decayed_at, last_seen_at, due_at)
SELECT m.user_id,
       'vocab:' || CAST(m.vocabulary_word_id AS VARCHAR),
       'vocab',
       'vocab.passage.' || CAST(w.passage_id AS VARCHAR),
       m.correct_count + m.incorrect_count, m.correct_count, m.incorrect_count,
       LEAST(m.correct_count + m.incorrect_count, 10),
       LEAST(m.correct_count + m.incorrect_count, 10) * CAST(m.incorrect_count AS DOUBLE PRECISION)
           / (m.correct_count + m.incorrect_count),
       (LEAST(m.correct_count + m.incorrect_count, 10) * CAST(m.incorrect_count AS DOUBLE PRECISION)
           / (m.correct_count + m.incorrect_count) + 1.2)
           / (LEAST(m.correct_count + m.incorrect_count, 10) + 4.0),
       COALESCE(m.last_practiced_at, CURRENT_TIMESTAMP),
       m.last_practiced_at,
       COALESCE(m.last_practiced_at, CURRENT_TIMESTAMP)
FROM word_mastery m
JOIN vocabulary_words w ON w.id = m.vocabulary_word_id
WHERE m.correct_count + m.incorrect_count > 0;

INSERT INTO user_concept_state
    (user_id, concept_key, kind, skill_key, attempts, correct_count, incorrect_count,
     w_total, w_wrong, weakness_score, decayed_at, last_seen_at, due_at)
SELECT m.user_id,
       'conj:' || CAST(m.conjunction_entry_id AS VARCHAR),
       'conj',
       'conj.cat.' || CAST(e.category_id AS VARCHAR),
       m.correct_count + m.incorrect_count, m.correct_count, m.incorrect_count,
       LEAST(m.correct_count + m.incorrect_count, 10),
       LEAST(m.correct_count + m.incorrect_count, 10) * CAST(m.incorrect_count AS DOUBLE PRECISION)
           / (m.correct_count + m.incorrect_count),
       (LEAST(m.correct_count + m.incorrect_count, 10) * CAST(m.incorrect_count AS DOUBLE PRECISION)
           / (m.correct_count + m.incorrect_count) + 1.2)
           / (LEAST(m.correct_count + m.incorrect_count, 10) + 4.0),
       COALESCE(m.last_practiced_at, CURRENT_TIMESTAMP),
       m.last_practiced_at,
       COALESCE(m.last_practiced_at, CURRENT_TIMESTAMP)
FROM conjunction_mastery m
JOIN conjunction_entries e ON e.id = m.conjunction_entry_id
WHERE m.correct_count + m.incorrect_count > 0;

-- word_mastery / conjunction_mastery are intentionally NOT dropped here: nothing writes
-- to them after this release; drop them in V9 once the new tables are verified.
```

Notes:

- The migrated rows cap `w_total` at 10 (the steady-state maximum for concepts, see 3.1) and keep the raw `correct_count`, so "mastered = correct_count ≥ 3" in the progress panel keeps working.
- Skill rows are not back-filled from old mastery data; they build up from the first answer after release.
- `WordMastery`, `ConjunctionMastery`, their repositories, `MasteryUpdater` and `MasteryUpdaterTest` are deleted. `ProgressServiceImpl` switches to `UserConceptStateRepository.findByUserIdAndKind(userId, "vocab")`, filters `correctCount >= 3`, and groups by the passage id parsed from `skill_key` (`vocab.passage.{id}`); this also removes the current lazy-load N+1 through `getVocabularyWord().getPassage()`.
- Entities use plain `Long userId` columns (no `@ManyToOne`), `Instant` for timestamps as in the existing entities, `double` for the weights.
- `answer_log.item_ref` formats: `vocab:412`, `conj:17`, `modal:9`, `cq:55` (comprehension question), `quizq:531#1` (exam question 531, blank 1; `#1` also for single-blank and non-grammar questions).

---

## 3. Weakness score

### 3.1 State and constants

Each skill row and each concept row keeps decayed evidence `N = w_total`, `W = w_wrong` and the time `decayed_at` they were last brought up to date.

| Constant | Value | Meaning |
|---|---|---|
| `HALF_LIFE_DAYS` | 30 | Time half-life of evidence |
| `GAMMA_CONCEPT` | 0.90 | Per-observation retention for concepts (effective window ≈ 10 answers, max `N` = 10) |
| `GAMMA_SKILL` | 0.97 | Per-observation retention for skills (window ≈ 33 answers) |
| `PRIOR_ALPHA`, `PRIOR_BETA` | 1.2, 2.8 | Beta prior: mean 0.30, strength 4 pseudo-answers |
| `COLLATERAL_WEIGHT` | 0.5 | Weight of the wrong observation given to the *chosen* concept |
| `MIN_ATTEMPTS` | 3 | Below this a node is reported as `INSUFFICIENT_DATA` |
| `CONFUSION_HALF_LIFE_DAYS` | 45 | Time half-life of a confusion pair |

Put them in one class `analysis.WeaknessParams` (plain constants; no config binding needed yet).

### 3.2 Update rule (pure function, `analysis.WeaknessMath`)

For an observation at time `t` with weight `a` (1.0, or 0.5 for collateral) and `x = 1` if wrong, `0` if correct:

```
d  = gamma^a * 2^(-(t - decayed_at) / HALF_LIFE)      (days; clamp negative gaps to 0)
N' = N * d + a
W' = W * d + a * x
decayed_at' = t
weakness_score' = (W' + 1.2) / (N' + 4.0)
```

Also: `attempts++`, `correct_count++` or `incorrect_count++` (raw counters, only for weight-1 observations), `last_seen_at = t`, `last_wrong_at = t` when wrong.

Reading at a later time `now` without a new answer:

```
d = 2^(-(now - decayed_at) / HALF_LIFE)
weakness(now) = (W * d + 1.2) / (N * d + 4.0)
confidence(now) = N * d / (N * d + 4.0)
```

Properties: a never-seen node scores 0.30 (the prior). Old evidence fades, so an untouched node drifts back toward 0.30 rather than staying "strong" or "weak" forever. The displayed score is `round(100 * weakness)`. Status: `INSUFFICIENT_DATA` if `attempts < 3`, else `WEAK` if weakness ≥ 0.45, `OK` if ≥ 0.25, `STRONG` otherwise.

### 3.3 What one answer updates

For each `ItemOutcome` (section 4) in an event, in the listener's single transaction:

1. Insert one `answer_log` row.
2. If `concept != null`: update that concept row with `a = 1`, then update its SRS fields (3.4).
3. Skill weights: build a map `skillKey → weight`:
   - every key in `skillKeys` and each of their ancestors → 1.0;
   - if wrong and `chosen != null`: `chosen.skillKey` and its ancestors → 0.5, unless already present (keep the max).
   Apply the update rule once per map entry with `GAMMA_SKILL`. This is the roll-up: leaf, parent and root are each updated directly, at most about 6 rows, no rescans. A parent is therefore the decayed error rate over all answers beneath it.
4. If wrong and `chosen != null`:
   - update the chosen concept row with `a = 0.5`, `x = 1` (score only; raw counters untouched; SRS: `due_at = min(due_at, t + 1 day)`);
   - upsert `user_confusion(expected = concept.key, chosen = chosen.key)`: `weight = weight * 2^(-(t - decayed_at)/45d) + 1`, `hit_count++`, `decayed_at = last_at = t`.

Rows are created on first use with `N = W = 0`, `decayed_at = t`.

### 3.4 SRS fields (concept rows only; simple SM-2 variant so Stage 3 can start from real data)

- Wrong (weight 1): `reps = 0`, `lapses++`, `ease = max(1.3, ease - 0.2)`, `interval_days = 0`, `due_at = t + 10 minutes`.
- Correct, and (`due_at` is null or `t >= due_at` or `reps == 0`): `reps++`; `interval_days = 1` if `reps == 1`, `3` if `reps == 2`, else `interval_days * ease`; `ease = min(2.8, ease + 0.05)`; `due_at = t + interval_days`.
- Correct but before `due_at` (repeat in the same session): leave the schedule alone.

### 3.5 Worked example

A user answers four passage-12 vocabulary questions on the word `vocab:412` in one session (no time gap): wrong, wrong, correct, wrong.

Concept `vocab:412` (`gamma = 0.9`):

| # | Answer | N | W | weakness = (W+1.2)/(N+4) | Shown |
|---|---|---|---|---|---|
| 0 | — | 0 | 0 | 0.300 | 30 |
| 1 | wrong | 1.000 | 1.000 | 0.440 | 44 |
| 2 | wrong | 0.9·1 + 1 = 1.900 | 1.900 | 0.525 | 53 |
| 3 | correct | 0.9·1.9 + 1 = 2.710 | 0.9·1.9 = 1.710 | 0.434 | 43 |
| 4 | wrong | 0.9·2.71 + 1 = 3.439 | 0.9·1.71 + 1 = 2.539 | 0.503 | 50 |

Thirty days later with no practice (`d = 0.5`): `N = 1.720`, `W = 1.270`, weakness = 2.470 / 5.720 = 0.432. If the user then answers correctly on that day (`d = 0.9 · 0.5 = 0.45`): `N = 2.548`, `W = 1.143`, weakness = 0.358.

Skills `vocab.passage.12` and `vocab` receive the same four observations with `gamma = 0.97`: 0.440 → 0.531 → 0.450 → 0.518.

If answer 1 was "picked the meaning of `vocab:377` instead": `vocab:377` gets a collateral update (`N = 0.5`, `W = 0.5`, weakness = 1.7 / 4.5 = 0.378), and `user_confusion(vocab:412 → vocab:377)` gets `weight = 1`, `hit_count = 1`.

---

## 4. Event contract

### 4.1 Types (package `exercise.event`; replaces the current record, `LearnableKind` is deleted)

```java
public enum AnswerSource {
    PASSAGE_VOCAB, CONJUNCTION_EXERCISE, CONJUNCTION_CATEGORY_QUIZ,
    MODAL_CATEGORY_QUIZ, MODAL_TRANSLATION_QUIZ, PASSAGE_QUESTION, EXAM_QUIZ
}

/** A concrete learnable plus the skill it lives under. */
public record ConceptRef(String conceptKey, String skillKey) {}

public record ItemOutcome(
        String itemRef,            // what was asked, e.g. "vocab:412", "cq:55", "quizq:531#2"
        List<String> skillKeys,    // leaf skills this outcome is evidence for (never empty)
        ConceptRef concept,        // nullable: the expected concept
        boolean correct,
        ConceptRef chosen,         // nullable: the concept the user picked instead (wrong answers only)
        String answerText) {}      // nullable: raw typed text / option letter / option index

public record ExerciseAnsweredEvent(
        Long userId,
        AnswerSource source,
        ExerciseType exerciseType, // nullable for PASSAGE_QUESTION and EXAM_QUIZ
        Instant answeredAt,
        List<ItemOutcome> outcomes) {}
```

Keys are built only through `core.learning.SkillKeys` / `ConceptKeys`. `exercise` still imports nothing from `analysis`.

### 4.2 Listener

`analysis.AnswerAnalyzer` (`@Component @AnalysisModule`, synchronous `@EventListener`, same transaction as the submit, as today) implements 3.3 using `WeaknessMath` and four repositories. It replaces `MasteryUpdater`.

### 4.3 Producers

A small helper in `exercise.engine`, `SubmittedAnswers.selectedByItemId(ExerciseSubmissionDto)`, returns `Map<String,String>`: `answers` (itemId → selectedOptionId) merged with `matchAnswers` (leftId → rightId). All producers ignore ids that do not belong to the loaded content (as the two existing ones already do).

| Producer | Change | Sends |
|---|---|---|
| `exercise.passage.ExerciseServiceImpl` | Extend `publishAnswered` | source `PASSAGE_VOCAB`; per graded item: itemRef/concept `vocab:{itemId}`, skill `vocab.passage.{passageId}`, `chosen = vocab:{selected}` when wrong and the selected id is a different word of this passage. TYPING: `answerText = typedText`; `chosen` = the other word of the passage whose primary term equals the typed text (case-insensitive), else null. |
| `exercise.conjunction.ConjunctionExerciseServiceImpl` | Same | source `CONJUNCTION_EXERCISE`, keys `conj:{id}` / `conj.cat.{categoryId}`. |
| `ConjunctionCategoryQuizServiceImpl.submit` | Add `userId` parameter, make the method `@Transactional` (class is read-only today), inject `ApplicationEventPublisher`; controller passes `@AuthenticationPrincipal` | source `CONJUNCTION_CATEGORY_QUIZ`, type `MULTIPLE_CHOICE`; load both entries with `findAllById`; `concept = (conj:{itemId}, conj.cat.{its category})`, `skillKeys = [that skill]`, `chosen = (conj:{selected}, conj.cat.{its category})`. |
| `ModalCategoryQuizServiceImpl.submit` | Same changes | source `MODAL_CATEGORY_QUIZ`, keys `modal:{id}` / `modal.cat.{categoryId}`. |
| `ModalTranslationQuizServiceImpl.submit` | Same changes | source `MODAL_TRANSLATION_QUIZ`, same keys. |
| `exercise.question.QuestionServiceImpl.submit` | Inject publisher, publish one event per submit | source `PASSAGE_QUESTION`, type null; itemRef `cq:{questionId}`, `skillKeys = [reading.{questionType}]`, no concept, `answerText = selectedOptionIndex`. Published on every submit even though `question_attempts` is upserted. |
| **New** `exercise.quiz.QuizAnswerServiceImpl` | New endpoint below | source `EXAM_QUIZ`. Grammar set: one outcome per blank per the blame rule in 1.5, itemRef `quizq:{id}#{blank}`, `concept = (form:{code}, baseSkill)`, `chosen = (form:{code}, its baseSkill)` or the `mword` pair. Other sets: one outcome, `skillKeys = [exam.{kind}]`, no concept. `answerText` = selected letter. |

Known limitation to keep in mind: in the modal data the same term appears in several categories (`could` is in ABILITY, POSSIBILITY, REQUEST, PERMISSION as separate rows), so modal category-quiz confusions are noisier than conjunction ones.

### 4.4 New endpoint: past-exam answers

`POST /api/quizzes/{quizSetId}/answers` (authenticated; controller in `exercise.quiz`, not in `content.quiz`). The frontend calls it once per click with a single answer; a list is accepted so a whole set can be sent too.

Request:

```json
{ "answers": [ { "questionId": 531, "selectedOption": "C" } ] }
```

Response:

```json
{
  "results": [
    { "questionId": 531, "correct": false, "correctOption": "A",
      "skillKeys": ["grammar.tense.past_perfect", "grammar.passive"] }
  ],
  "correctCount": 0,
  "totalCount": 1
}
```

Rules: 404 if the set does not exist; 400 if a question is not in the set or `selectedOption` is not A–E. `skillKeys` in the response are the question's stored tags (the frontend can show "bu soru şu konudan"). Nothing is persisted in the exercise module; the log lives in analysis, so with `app.modules.analysis.enabled=false` the endpoint still grades and simply records nothing.

### 4.5 Content changes for the tags

- `QuizSet.kind` (String) and `QuizQuestion.skillKeys` (String) fields; `SeedQuizSet.kind`; add `"kind"` to the six sets in `quizzes-seed.json` (same values as the V8 `UPDATE`s). H2 tests get the value through the seeder, PostgreSQL through V8.
- `QuizDataSeeder`: when inserting a set, fill `skillKeys` per question — grammar: distinct union over blanks of `baseSkill` (+ `grammar.passive`) of the correct option; others: `exam.{kind}`. After seeding, a backfill pass does the same for existing questions where `skill_keys IS NULL` (needed once on existing databases, idempotent afterwards).

---

## 5. Read API

### 5.1 REST (`analysis.WeaknessController`, `@AnalysisModule`, base `/api/analysis`, current user from the principal)

`GET /api/analysis/weaknesses?limit=10&minAttempts=3` — leaf skills (no children among the user's rows), ranked by current weakness.

```json
[
  { "skillKey": "conj.cat.3", "label": "ZITLIK BAĞLAÇLARI", "parentKey": "conj", "parentLabel": "Bağlaçlar",
    "score": 62, "weakness": 0.618, "confidence": 0.71, "status": "WEAK",
    "attempts": 23, "correctCount": 9, "incorrectCount": 14,
    "lastSeenAt": "2026-12-07T10:15:00Z", "lastWrongAt": "2026-12-07T10:15:00Z" }
]
```

`GET /api/analysis/skills` — every skill row of the user as a tree, for the dashboard overview. Same node shape as above plus `children: [...]`. Roots: `vocab`, `conj`, `modal`, `grammar`, `reading`, `exam`.

`GET /api/analysis/concepts/weak?kind=vocab&skillKey=vocab.passage.12&limit=20` — weakest concepts; `kind` and `skillKey` (prefix match) are optional.

```json
[
  { "conceptKey": "vocab:412", "kind": "vocab", "term": "phenomenon", "meaning": "olgu, olay",
    "skillKey": "vocab.passage.12", "skillLabel": "Kelime · The Bystander Effect",
    "score": 50, "weakness": 0.503, "attempts": 4, "correctCount": 1, "incorrectCount": 3,
    "dueAt": "2026-12-07T10:25:00Z", "lastSeenAt": "2026-12-07T10:15:00Z" }
]
```

`GET /api/analysis/confusions?limit=20&kind=conj` — strongest pairs, time-decayed to now, the two directions of a pair merged.

```json
[
  { "kind": "conj",
    "a": { "conceptKey": "conj:17", "term": "despite", "meaning": "-e rağmen", "skillLabel": "ZITLIK BAĞLAÇLARI" },
    "b": { "conceptKey": "conj:4",  "term": "because of", "meaning": "-den dolayı", "skillLabel": "NEDEN SÖYLEYEN BAĞLAÇLAR" },
    "strength": 2.7, "count": 3, "aExpectedCount": 2, "bExpectedCount": 1,
    "lastAt": "2026-12-07T10:15:00Z" }
]
```

Labels come from `analysis.SkillCatalog` / `analysis.ConceptCatalog` (analysis may read content repositories): static Turkish labels for `grammar.*`, `reading.*`, `exam.*`, the roots and `form:*` / `mword:*`; category and passage titles and entry term/meaning loaded by id in one batch per request. Unknown ids (deleted content) fall back to the raw key.

`/api/progress/me` is unchanged in shape.

### 5.2 Java interface for Stage 3 (`analysis.WeaknessQueryService`, public, implemented by `WeaknessQueryServiceImpl`)

```java
public interface WeaknessQueryService {

    /** Leaf skills ranked by current (time-decayed) weakness; only skills with attempts >= MIN_ATTEMPTS. */
    List<SkillWeakness> topWeakSkills(Long userId, int n);

    /** Current weakness for the given skills; never-seen skills are returned with the prior (0.30). For weighted sampling. */
    Map<String, Double> skillWeights(Long userId, Collection<String> skillKeys);

    /** Weakest concepts, optionally restricted to a kind and/or a skill-key prefix (both nullable). */
    List<ConceptWeakness> weakConcepts(Long userId, String kind, String skillKeyPrefix, int n);

    /** Concepts this user mixes up with the given one (both directions), strongest first. For distractor choice. */
    List<ConfusedConcept> confusedConceptsFor(Long userId, String conceptKey, int n);

    /** Concepts whose due_at <= now, most overdue first. */
    List<DueConcept> dueItems(Long userId, Instant now, int n);

    /** item_ref values answered since the given time, so selection can avoid immediate repeats. */
    Set<String> recentlySeenItemRefs(Long userId, Instant since);
}

public record SkillWeakness(String skillKey, double weakness, double confidence, int attempts, Instant lastSeenAt) {}
public record ConceptWeakness(String conceptKey, String kind, String skillKey, double weakness, int attempts, Instant dueAt) {}
public record ConfusedConcept(String conceptKey, double strength, int count) {}
public record DueConcept(String conceptKey, String kind, String skillKey, Instant dueAt, double intervalDays, double ease, int reps, int lapses) {}
```

Per-user row counts are small (tens of skills, at most a few thousand concepts), so `topWeakSkills`, `weakConcepts` and `confusedConceptsFor` load the user's rows, apply time decay in Java and sort; `dueItems` uses the `(user_id, due_at)` index. Stage 3 finds candidate exam questions for a skill with `QuizQuestion.skillKeys` and candidate entries for a concept with `ConceptKeys.idOf`.

---

## 6. Implementation order and tests

### 6.1 Order

1. `core.learning.SkillKeys`, `ConceptKeys` (+ unit tests).
2. `V8__error_analysis.sql`; entities `AnswerLog`, `UserSkillState`, `UserConceptState`, `UserConfusion` and repositories; `QuizSet.kind`, `QuizQuestion.skillKeys`.
3. `WeaknessParams`, `WeaknessMath` (pure) + tests.
4. Event types (4.1); `AnswerAnalyzer`; delete `MasteryUpdater`, `WordMastery`, `ConjunctionMastery` and their repositories/tests; adapt `ProgressServiceImpl` and its test.
5. Update the two existing producers; add `SubmittedAnswers`; fix `ExerciseServiceImplTest` / `ConjunctionExerciseServiceImplTest`.
6. Three category/translation quiz producers (+ controller principal) and `QuestionServiceImpl`.
7. `GrammarFormClassifier` + seed `kind` + seeder tagging/backfill.
8. `exercise.quiz` endpoint.
9. `WeaknessQueryService`, catalogs, `WeaknessController`.
10. Frontend: `features/quizzes/api.ts` `submitQuizAnswers`, called fire-and-forget from `QuizRunner.selectOption` (client-side grading stays for instant feedback); `features/analysis` types/api for the three read endpoints; dashboard sections "Zayıf konular", "Karıştırılan kavramlar", "Zayıf kelimeler". Category-quiz frontends need no change (same payloads).
11. README: update the module table/endpoint list.

### 6.2 Tests

Unit — `WeaknessMathTest`
- Fresh node scores 0.30; first wrong → 0.44; the four-answer sequence of 3.5 gives 0.440 / 0.525 / 0.434 / 0.503 (tolerance 1e-3).
- 30 days idle halves `N` and `W` (0.432 in the example); a negative time gap is treated as 0.
- Weight 0.5 wrong on a fresh node → 0.378.
- Score stays within (0, 1); 50 consecutive wrong answers converge below 1 and `N` never exceeds `1 / (1 - gamma)`.
- SRS: wrong resets `reps`, lowers `ease` (floor 1.3), due in 10 minutes; correct sequence gives intervals 1, 3, 3·ease; early correct leaves the schedule unchanged.

Unit — `SkillKeysTest`, `ConceptKeysTest`: `ancestors`, `kindOf`, `idOf` (null for `form:`).

Unit — `GrammarFormClassifierTest`
- `had been` → `past_perfect`; `must have been observed` → `modal_have_been_v3`, passive, modal `must`; `to be delivered` → `to_be_v3`, passive; `Having followed` → `having_v3`; `have not been allowed` → `present_perfect_passive`; `came` and `delivered` → `simple_past`; `progress` → `simple_present`.
- `classifyOption("had turned / to be delivered")` returns two tags.
- Smoke test over the seed: every option of every set-1 question classifies without exception and every question gets at least one skill key.

Unit — listener (`AnswerAnalyzerTest`, Mockito like the old `MasteryUpdaterTest`)
- Correct vocab answer creates the concept row, the leaf and root skill rows and one log row; no confusion row.
- Wrong answer with `chosen`: confusion row upserted, chosen concept gets the 0.5 update, expected concept's raw `incorrect_count` is 1 and chosen concept's raw counters are unchanged.
- Two skill keys under one parent update the parent once.
- Outcome without concept (comprehension) touches only skills and the log.

Unit — producers
- `ExerciseServiceImplTest`: published event carries `vocab:` keys, the passage skill and `chosen` for a wrong MC answer; matching uses `rightId`; typing matches another word's term.
- `ConjunctionCategoryQuizServiceImplTest`: `chosen.skillKey` is the selected entry's own category; unknown ids are dropped.
- `QuizAnswerServiceImplTest`: blame rule — tense differs in blank 2 only → one outcome for blank 2; same codes with `must` vs `may` → `mword` confusion; all blanks equal → all base skills blamed; non-grammar set → single `exam.*` outcome; question from another set → 400.
- `ProgressServiceImplTest`: mastered words counted from `user_concept_state`.

Integration — `ErrorAnalysisIntegrationTest` (`@SpringBootTest`, H2, MockMvc, pattern of `AuthAndProgressIntegrationTest`)
1. Register and log in.
2. `GET /api/conjunctions/category-quiz?count=3`, submit with one deliberately wrong option.
3. `GET /api/quizzes`, take set 1, `POST /api/quizzes/{id}/answers` with a wrong letter for its first question.
4. Assert `GET /api/analysis/skills` contains `conj` and `grammar` roots with attempts > 0; `GET /api/analysis/confusions` contains the conjunction pair; `GET /api/analysis/weaknesses?minAttempts=1` is non-empty; `/api/progress/me` still returns 200.

---

## 7. Deliberately left for later

- Reductions topic and the context-cue engine (`findContextCue`, tense cue rules) — would add `grammar.reduction` and cue-level concepts.
- Tagging sentence-completion / paragraph questions with the conjunction category of their connector (needs boundary-aware matching; short terms like `as`, `for`, `so` are noisy).
- Sending question polarity from the category quizzes for a more exact credit on "DEĞİLDİR" questions.
- Spelling-error analysis from `answer_log.answer_text` for typing answers.
- A rebuild job that replays `answer_log` to recompute all state after a formula or taxonomy change (the log is designed for it).
- Back-filling `user_skill_state` from the migrated mastery rows.
- Dropping `word_mastery` / `conjunction_mastery` (V9).
- Concurrency hardening: two parallel submits by one user creating the same state row can hit the unique constraint and fail that request; the frontend sends answers one at a time, so no locking is added now.
- Analysis errors still roll back the submit (synchronous listener in the same transaction, as today); moving to an after-commit listener is a later choice.
- Fading a confusion pair when the expected concept is later answered correctly with the confuser among the options (options are not sent on submit today); only time decay applies.
