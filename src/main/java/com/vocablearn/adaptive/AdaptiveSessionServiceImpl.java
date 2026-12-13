package com.vocablearn.adaptive;

import com.vocablearn.adaptive.ContentIndex.ConceptItem;
import com.vocablearn.adaptive.ContentIndex.ExamItem;
import com.vocablearn.adaptive.ContentIndex.Snapshot;
import com.vocablearn.adaptive.PlannedUnit.Reason;
import com.vocablearn.adaptive.dto.AdaptiveItemDto;
import com.vocablearn.adaptive.dto.AdaptiveSessionDto;
import com.vocablearn.adaptive.dto.AdaptiveSummaryDto;
import com.vocablearn.adaptive.dto.AnswerRequestDto;
import com.vocablearn.adaptive.dto.AnswerResultDto;
import com.vocablearn.adaptive.dto.ExplanationDto;
import com.vocablearn.adaptive.dto.FocusSkillDto;
import com.vocablearn.adaptive.dto.ItemAnswerDto;
import com.vocablearn.adaptive.dto.ItemFeedbackDto;
import com.vocablearn.adaptive.dto.OptionDto;
import com.vocablearn.adaptive.dto.PairAnswerDto;
import com.vocablearn.adaptive.dto.PairResultDto;
import com.vocablearn.adaptive.dto.PairSideDto;
import com.vocablearn.adaptive.dto.PlanDto;
import com.vocablearn.analysis.SkillCatalog;
import com.vocablearn.analysis.WeaknessQueryService.ConceptState;
import com.vocablearn.analysis.WeaknessQueryService.SkillWeakness;
import com.vocablearn.analysis.WeaknessQueryService;
import com.vocablearn.content.quiz.QuizQuestion;
import com.vocablearn.content.quiz.QuizQuestionRepository;
import com.vocablearn.content.quiz.QuizSkillTagger;
import com.vocablearn.core.exception.BadRequestException;
import com.vocablearn.core.learning.ConceptKeys;
import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.core.learning.SkillKeys;
import com.vocablearn.exercise.event.AnswerPublisher;
import com.vocablearn.exercise.event.AnswerSource;
import com.vocablearn.exercise.event.ConceptRef;
import com.vocablearn.exercise.event.ItemOutcome;
import com.vocablearn.exercise.quiz.QuizAnswerServiceImpl;
import com.vocablearn.exercise.session.ExerciseSession;
import com.vocablearn.exercise.session.ExerciseSessionService;
import com.vocablearn.exercise.session.IssuedItem;
import com.vocablearn.exercise.session.IssuedOption;
import com.vocablearn.exercise.session.IssuedPair;
import com.vocablearn.exercise.session.SessionPayload;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Aşama 3 study sessions: plan (weighted by weakness, due reviews first),
 * generate items from templates, store the answer key server-side, grade on
 * the server and publish the outcomes so Aşama 2's analysis (and with it
 * spaced repetition) keeps learning.
 */
@Service
@AdaptiveModule
@RequiredArgsConstructor
@Transactional
public class AdaptiveSessionServiceImpl implements AdaptiveSessionService {

	private final ContentIndex contentIndex;
	private final WeaknessQueryService weaknessQueries;
	private final ExerciseSessionService sessionService;
	private final QuizQuestionRepository quizQuestionRepository;
	private final AnswerPublisher answerPublisher;
	private final SkillCatalog skillCatalog;
	private final Clock clock;
	private final SecureRandom seeds = new SecureRandom();

	@Override
	public AdaptiveSessionDto create(Long userId, Integer size) {
		return create(userId, size == null ? AdaptiveParams.DEFAULT_SIZE : size, seeds.nextLong());
	}

	/** Deterministic variant for tests: same seed + clock + DB state gives the same session. */
	AdaptiveSessionDto create(Long userId, int requestedSize, long seed) {
		int size = Math.max(AdaptiveParams.MIN_SIZE, Math.min(AdaptiveParams.MAX_SIZE, requestedSize));
		Instant now = clock.instant();
		Snapshot index = contentIndex.get();
		UserContext user = UserContext.load(userId, weaknessQueries);
		int reviewedToday = sessionService.reviewedToday(userId, AdaptiveParams.PURPOSE, startOfDay(now));

		Set<String> weightKeys = new LinkedHashSet<>(index.supportedSkills());
		SessionPlanner.Input input = new SessionPlanner.Input(user, index,
				weaknessQueries.topWeakSkills(userId, AdaptiveParams.WEAK_SKILL_POOL, AdaptiveParams.WEAK_MIN_ATTEMPTS),
				weaknessQueries.skillWeights(userId, weightKeys),
				weaknessQueries.recentlySeenItemRefs(userId, now.minus(AdaptiveParams.RECENT_CONCEPT)),
				weaknessQueries.recentlySeenItemRefs(userId, now.minus(AdaptiveParams.RECENT_EXAM)),
				size, Math.max(0, AdaptiveParams.DAILY_REVIEW_CAP - reviewedToday), now);

		List<PlannedUnit> units = new ArrayList<>();
		List<IssuedItem> items = new ArrayList<>();
		SessionPlanner.Plan plan = new SessionPlanner(input, new Random(seed), unit -> {
			Random itemRng = new Random(seed * 31 + units.size() + 1);
			Optional<IssuedItem> item = unit.isReading()
					? Optional.ofNullable(index.readingById().get(unit.readingQuestionId()))
							.map(r -> TemplateEngine.renderReading(unit, r, "tmp"))
					: unit.isExam()
							? Optional.ofNullable(index.examById().get(unit.quizQuestionId()))
									.map(q -> TemplateEngine.renderExam(unit, q, "tmp"))
							: TemplateEngine.renderConcept(unit, index, user, "tmp", itemRng);
			item.ifPresent(i -> {
				units.add(unit);
				items.add(i);
			});
			return item.isPresent();
		}).run();

		List<IssuedItem> ordered = foldMatching(shuffle(units, items, new Random(seed ^ 0x5DEECE66DL)), index,
				new Random(seed + 7));
		Map<String, String> labels = skillCatalog.labels(skillKeysOf(ordered, plan.focusSkills()));
		int unitCount = 0;
		for (int i = 0; i < ordered.size(); i++) {
			IssuedItem item = ordered.get(i);
			item.setItemId("i" + (i + 1));
			item.setSkillLabel(labels.get(item.getSkillKey()));
			unitCount += item.unitCount();
		}
		SessionPayload payload = new SessionPayload();
		payload.setItems(ordered);
		ExerciseSession session = sessionService.create(userId, AdaptiveParams.PURPOSE, seed, payload,
				AdaptiveParams.SESSION_TTL, unitCount, 0); // reviews count toward the daily cap only once answered
		return toDto(session, payload, focus(plan.focusSkills(), user, labels, userId));
	}

	@Override
	@Transactional(readOnly = true)
	public AdaptiveSessionDto get(Long userId, String sessionId) {
		ExerciseSession session = sessionService.loadOwned(userId, sessionId, AdaptiveParams.PURPOSE);
		SessionPayload payload = sessionService.read(session);
		List<String> weakSkills = payload.getItems().stream()
				.filter(i -> Reason.WEAK.name().equals(i.getReason()) && i.getSkillKey() != null)
				.map(IssuedItem::getSkillKey).distinct().limit(3).toList();
		Map<String, String> labels = skillCatalog.labels(weakSkills);
		List<FocusSkillDto> focus = weakSkills.stream()
				.map(k -> new FocusSkillDto(k, labels.getOrDefault(k, k), -1)).toList();
		return toDto(session, payload, focus);
	}

	@Override
	public AnswerResultDto answer(Long userId, String sessionId, AnswerRequestDto request) {
		if (request == null || request.answers() == null || request.answers().isEmpty()) {
			throw new BadRequestException("answers is required");
		}
		ExerciseSession session = sessionService.loadOpen(userId, sessionId, AdaptiveParams.PURPOSE);
		SessionPayload payload = sessionService.read(session);
		Snapshot index = contentIndex.get();

		// Validate everything first: all-or-nothing per request.
		Set<String> seen = new HashSet<>();
		for (ItemAnswerDto a : request.answers()) {
			IssuedItem item = a == null || a.itemId() == null ? null : payload.item(a.itemId());
			if (item == null) {
				throw new BadRequestException("Unknown item");
			}
			if (item.getAnsweredAt() != null || !seen.add(item.getItemId())) {
				throw new BadRequestException("Item " + item.getItemId() + " is already answered");
			}
			validateAnswer(item, a);
		}

		Instant now = clock.instant();
		Map<ExerciseType, List<ItemOutcome>> outcomesByType = new LinkedHashMap<>();
		List<ItemOutcome> examOutcomes = new ArrayList<>();
		List<ItemFeedbackDto> feedback = new ArrayList<>();
		int answeredUnits = 0;
		int correctUnits = 0;
		int reviewedUnits = 0;
		for (ItemAnswerDto a : request.answers()) {
			IssuedItem item = payload.item(a.itemId());
			item.setAnsweredAt(now);
			reviewedUnits += countReason(item, Reason.DUE);
			if ("MATCHING".equals(item.getType())) {
				Map<String, String> chosen = new HashMap<>();
				a.pairs().forEach(p -> chosen.put(p.leftId(), p.rightId()));
				Map<String, IssuedPair> byRight = new HashMap<>();
				item.getPairs().forEach(p -> byRight.put(p.getRightId(), p));
				boolean all = true;
				List<String> selected = new ArrayList<>();
				for (IssuedPair p : item.getPairs()) {
					String right = chosen.get(p.getLeftId());
					boolean ok = p.getRightId().equals(right);
					p.setCorrect(ok);
					all &= ok;
					selected.add(p.getLeftId() + ":" + right);
					answeredUnits++;
					correctUnits += ok ? 1 : 0;
					IssuedPair picked = byRight.get(right);
					// A wrong group is not a confusion with whichever term the group row came from.
					boolean conceptRight = Template.MATCH_TERM_MEANING.name().equals(item.getTemplate());
					ConceptRef chosenRef = conceptRight && !ok && picked != null && picked.getConceptKey() != null
							? new ConceptRef(picked.getConceptKey(), picked.getSkillKey())
							: null;
					outcomesByType.computeIfAbsent(ExerciseType.MATCHING, k -> new ArrayList<>())
							.add(new ItemOutcome(p.getConceptKey(), List.of(p.getSkillKey()),
									new ConceptRef(p.getConceptKey(), p.getSkillKey()), ok, chosenRef, right));
				}
				item.setSelectedPairs(selected);
				item.setCorrect(all);
			} else {
				String selected = a.selectedOptionId();
				boolean ok = selected.equals(item.getCorrectOptionId());
				item.setSelected(selected);
				item.setCorrect(ok);
				answeredUnits++;
				correctUnits += ok ? 1 : 0;
				if ("EXAM".equals(item.getType())) {
					examOutcomes.addAll(examOutcomes(item, selected, ok, index));
				} else if ("READING".equals(item.getType())) {
					// same item ref and skill as the passage page's questions, so both feed one history
					examOutcomes.add(new ItemOutcome(item.getExpectedRef(), List.of(item.getSkillKey()), null, ok, null,
							selected));
				} else if (item.getConceptKey() != null) {
					IssuedOption picked = item.option(selected);
					ConceptRef chosenRef = !ok && picked != null && picked.getConceptKey() != null
							? new ConceptRef(picked.getConceptKey(), picked.getSkillKey())
							: null;
					ExerciseType type = "FILL_BLANK".equals(item.getType()) ? ExerciseType.FILL_BLANK
							: ExerciseType.MULTIPLE_CHOICE;
					outcomesByType.computeIfAbsent(type, k -> new ArrayList<>())
							.add(new ItemOutcome(item.getConceptKey(), List.of(item.getSkillKey()),
									new ConceptRef(item.getConceptKey(), item.getSkillKey()), ok, chosenRef,
									picked == null ? null : picked.getText()));
				}
			}
			feedback.add(feedbackFor(item, index));
		}

		outcomesByType.forEach((type, outcomes) -> answerPublisher.publish(userId, AnswerSource.ADAPTIVE, type, outcomes));
		answerPublisher.publish(userId, AnswerSource.ADAPTIVE, null, examOutcomes);

		session.setAnsweredCount(session.getAnsweredCount() + answeredUnits);
		session.setReviewCount(session.getReviewCount() + reviewedUnits);
		session.setCorrectCount(session.getCorrectCount() + correctUnits);
		long answeredItems = payload.getItems().stream().filter(i -> i.getAnsweredAt() != null).count();
		boolean completed = answeredItems == payload.getItems().size();
		if (completed && session.getCompletedAt() == null) {
			session.setCompletedAt(now);
		}
		sessionService.write(session, payload);
		sessionService.save(session);
		return new AnswerResultDto(feedback, (int) answeredItems, payload.getItems().size(), session.getCorrectCount(),
				session.getAnsweredCount(), session.getUnitCount(), completed);
	}

	@Override
	@Transactional(readOnly = true)
	public AdaptiveSummaryDto summary(Long userId) {
		Instant now = clock.instant();
		Snapshot index = contentIndex.get();
		List<ConceptState> states = weaknessQueries.conceptStates(userId);
		int backlog = 0;
		Set<String> seenKeys = new HashSet<>();
		for (ConceptState s : states) {
			if (s.attempts() > 0) {
				seenKeys.add(s.conceptKey());
				if (s.dueAt() != null && !s.dueAt().isAfter(now)) {
					backlog++;
				}
			}
		}
		int reviewedToday = sessionService.reviewedToday(userId, AdaptiveParams.PURPOSE, startOfDay(now));
		int dueToday = Math.max(0, Math.min(backlog, AdaptiveParams.DAILY_REVIEW_CAP - reviewedToday));
		int newAvailable = (int) index.byConceptKey().keySet().stream().filter(k -> !seenKeys.contains(k)).count();
		List<SkillWeakness> weak = weaknessQueries.topWeakSkills(userId, 3, AdaptiveParams.WEAK_MIN_ATTEMPTS).stream()
				.filter(s -> s.weakness() >= AdaptiveParams.WEAK_MIN).toList();
		Map<String, String> labels = skillCatalog.labels(weak.stream().map(SkillWeakness::skillKey).toList());
		List<FocusSkillDto> focus = weak.stream()
				.map(s -> new FocusSkillDto(s.skillKey(), labels.getOrDefault(s.skillKey(), s.skillKey()),
						(int) Math.round(s.weakness() * 100)))
				.toList();
		return new AdaptiveSummaryDto(dueToday, backlog, reviewedToday, AdaptiveParams.DAILY_REVIEW_CAP, newAvailable, focus);
	}

	// ---- helpers ----------------------------------------------------------------------------

	static Instant startOfDay(Instant now) {
		LocalDate day = now.atZone(AdaptiveParams.ZONE).toLocalDate();
		return day.atStartOfDay(AdaptiveParams.ZONE).toInstant();
	}

	private static void validateAnswer(IssuedItem item, ItemAnswerDto a) {
		if ("MATCHING".equals(item.getType())) {
			if (a.pairs() == null || a.pairs().size() != item.getPairs().size()) {
				throw new BadRequestException("Every left item must be matched exactly once");
			}
			Set<String> lefts = new HashSet<>();
			Set<String> rights = new HashSet<>();
			Set<String> validLefts = new HashSet<>();
			Set<String> validRights = new HashSet<>();
			item.getPairs().forEach(p -> {
				validLefts.add(p.getLeftId());
				validRights.add(p.getRightId());
			});
			for (PairAnswerDto p : a.pairs()) {
				if (p == null || !validLefts.contains(p.leftId()) || !validRights.contains(p.rightId())
						|| !lefts.add(p.leftId()) || !rights.add(p.rightId())) {
					throw new BadRequestException("Malformed matching answer");
				}
			}
			return;
		}
		if (a.selectedOptionId() == null || item.option(a.selectedOptionId()) == null) {
			throw new BadRequestException("Option was not offered for " + item.getItemId());
		}
	}

	private List<ItemOutcome> examOutcomes(IssuedItem item, String selected, boolean correct, Snapshot index) {
		QuizQuestion question = quizQuestionRepository.findById(item.getQuizQuestionId())
				.orElseThrow(() -> new BadRequestException("Question no longer exists"));
		ExamItem exam = index.examById().get(question.getId());
		String setKind = exam != null ? exam.setKind() : question.getQuizSet().getKind();
		List<String> skills = question.getSkillKeys() != null
				? QuizSkillTagger.parse(question.getSkillKeys())
				: QuizSkillTagger.skillKeyList(setKind, question);
		return QuizAnswerServiceImpl.outcomesFor(setKind, question, selected, correct, skills);
	}

	private static List<IssuedItem> shuffle(List<PlannedUnit> units, List<IssuedItem> items, Random rng) {
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < items.size(); i++) {
			order.add(i);
		}
		List<IssuedItem> out = new ArrayList<>();
		for (int i : WeightedSampler.shuffled(order, rng)) {
			IssuedItem item = items.get(i);
			item.setReason(units.get(i).reason().name());
			out.add(item);
		}
		return out;
	}

	/**
	 * Recognition items (term → meaning) of one kind are folded into a single
	 * matching item when there are at least four; conj "which group" items
	 * likewise into a term ↔ group matching. At most one of each per session.
	 */
	static List<IssuedItem> foldMatching(List<IssuedItem> items, Snapshot index, Random rng) {
		List<IssuedItem> out = new ArrayList<>(items);
		Map<String, Template> recognition = new LinkedHashMap<>();
		recognition.put(ConceptKeys.VOCAB, Template.VOCAB_MC_MEANING);
		recognition.put(ConceptKeys.CONJUNCTION, Template.CONJ_MC_MEANING);
		recognition.put(ConceptKeys.MODAL, Template.MODAL_MC_MEANING);
		for (Template t : recognition.values()) {
			if (foldOnce(out, index, t, false, rng)) {
				break;
			}
		}
		foldOnce(out, index, Template.CONJ_MC_GROUP, true, rng);
		return out;
	}

	private static boolean foldOnce(List<IssuedItem> items, Snapshot index, Template template, boolean byGroup,
			Random rng) {
		List<IssuedItem> candidates = items.stream().filter(i -> template.name().equals(i.getTemplate())).toList();
		if (candidates.size() < 4) {
			return false;
		}
		List<PlannedUnit> units = new ArrayList<>();
		for (IssuedItem i : candidates) {
			units.add(PlannedUnit.concept(Reason.valueOf(i.getReason()), i.getConceptKey(), i.getSkillKey(), 0, 0));
		}
		Optional<IssuedItem> matching = TemplateEngine.renderMatching(units, index, byGroup, "tmp", rng);
		if (matching.isEmpty()) {
			return false;
		}
		Set<String> folded = new HashSet<>();
		matching.get().getPairs().forEach(p -> folded.add(p.getConceptKey()));
		int position = -1;
		for (int i = items.size() - 1; i >= 0; i--) {
			IssuedItem item = items.get(i);
			if (template.name().equals(item.getTemplate()) && folded.contains(item.getConceptKey())) {
				items.remove(i);
				position = i;
			}
		}
		items.add(Math.max(0, position), matching.get());
		return true;
	}

	private static int countReason(IssuedItem item, Reason reason) {
		if ("MATCHING".equals(item.getType())) {
			return (int) item.getPairs().stream().filter(p -> reason.name().equals(p.getReason())).count();
		}
		return reason.name().equals(item.getReason()) ? 1 : 0;
	}

	private static Set<String> skillKeysOf(List<IssuedItem> items, List<String> extra) {
		Set<String> keys = new LinkedHashSet<>(extra);
		for (IssuedItem i : items) {
			if (i.getSkillKey() != null) {
				keys.add(i.getSkillKey());
			}
		}
		return keys;
	}

	private List<FocusSkillDto> focus(List<String> skills, UserContext user, Map<String, String> labels, Long userId) {
		if (skills.isEmpty()) {
			return List.of();
		}
		Map<String, Double> w = weaknessQueries.skillWeights(userId, skills);
		return skills.stream()
				.map(k -> new FocusSkillDto(k, labels.getOrDefault(k, k),
						(int) Math.round(w.getOrDefault(k, AdaptiveParams.PRIOR) * 100)))
				.toList();
	}

	private AdaptiveSessionDto toDto(ExerciseSession session, SessionPayload payload, List<FocusSkillDto> focus) {
		Map<Reason, Integer> counts = new EnumMap<>(Reason.class);
		for (Reason r : Reason.values()) {
			counts.put(r, 0);
		}
		Snapshot index = contentIndex.get();
		List<AdaptiveItemDto> items = new ArrayList<>();
		for (IssuedItem item : payload.getItems()) {
			for (Reason r : Reason.values()) {
				counts.merge(r, countReason(item, r), Integer::sum);
			}
			items.add(toItemDto(item, index));
		}
		return new AdaptiveSessionDto(session.getId().toString(), session.getExpiresAt(),
				new PlanDto(counts.get(Reason.DUE), counts.get(Reason.WEAK), counts.get(Reason.NEW), counts.get(Reason.EXAM)),
				focus, session.getUnitCount(), session.getAnsweredCount(), session.getCorrectCount(),
				session.getCompletedAt() != null, items);
	}

	private static AdaptiveItemDto toItemDto(IssuedItem item, Snapshot index) {
		boolean answered = item.getAnsweredAt() != null;
		List<OptionDto> options = null;
		List<PairSideDto> left = null;
		List<PairSideDto> right = null;
		if ("MATCHING".equals(item.getType())) {
			left = item.getPairs().stream()
					.sorted(Comparator.comparing(IssuedPair::getLeftId, Comparator.comparingInt(AdaptiveSessionServiceImpl::num)))
					.map(p -> new PairSideDto(p.getLeftId(), p.getLeftText(), p.getReason())).toList();
			right = item.getPairs().stream()
					.sorted(Comparator.comparing(IssuedPair::getRightId, Comparator.comparingInt(AdaptiveSessionServiceImpl::num)))
					.map(p -> new PairSideDto(p.getRightId(), p.getRightText(), null)).toList();
		} else {
			options = item.getOptions().stream().map(o -> new OptionDto(o.getOptionId(), o.getText())).toList();
		}
		return new AdaptiveItemDto(item.getItemId(), item.getType(), item.getTemplate(), item.getReason(),
				item.getSkillLabel(), item.getInstruction(), item.getPrompt(), item.getHint(), item.getContextTitle(),
				item.getContext(), options, left, right,
				item.unitCount(), answered, answered ? feedbackFor(item, index) : null);
	}

	private static int num(String id) {
		try {
			return Integer.parseInt(id.substring(1));
		} catch (RuntimeException e) {
			return 0;
		}
	}

	static ItemFeedbackDto feedbackFor(IssuedItem item, Snapshot index) {
		boolean correct = Boolean.TRUE.equals(item.getCorrect());
		if ("MATCHING".equals(item.getType())) {
			List<PairResultDto> results = item.getPairs().stream()
					.map(p -> new PairResultDto(p.getLeftId(), Boolean.TRUE.equals(p.getCorrect()))).toList();
			List<PairAnswerDto> correctPairs = item.getPairs().stream()
					.map(p -> new PairAnswerDto(p.getLeftId(), p.getRightId())).toList();
			return new ItemFeedbackDto(item.getItemId(), correct, null, null, results, correctPairs, null);
		}
		String chosenTerm = null;
		String chosenMeaning = null;
		IssuedOption picked = item.getSelected() == null ? null : item.option(item.getSelected());
		if (!correct && picked != null && picked.getConceptKey() != null) {
			ConceptItem c = index.byConceptKey().get(picked.getConceptKey());
			if (c != null) {
				chosenTerm = c.term();
				chosenMeaning = c.meaning();
			}
		}
		ExplanationDto explanation = new ExplanationDto(item.getExplanationTerm(), item.getExplanationMeaning(),
				item.getExplanationExample(), chosenTerm, chosenMeaning, item.getExplanationNote());
		return new ItemFeedbackDto(item.getItemId(), correct, item.getCorrectOptionId(), item.getSelected(), null, null,
				explanation);
	}

	static String examSkill(ExamItem q) {
		return q.skillKeys().isEmpty() ? SkillKeys.EXAM : q.skillKeys().get(0);
	}
}
