package com.vocablearn.analysis;

import com.vocablearn.core.learning.SkillKeys;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Per-user row counts are small (tens of skills, at most a few thousand
 * concepts), so rankings load the user's rows and decay/sort in Java.
 */
@Service
@AnalysisModule
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WeaknessQueryServiceImpl implements WeaknessQueryService {

	private final UserSkillStateRepository skillStateRepository;
	private final UserConceptStateRepository conceptStateRepository;
	private final UserConfusionRepository confusionRepository;
	private final AnswerLogRepository answerLogRepository;
	private final Clock clock;

	@Override
	public List<ConceptState> conceptStates(Long userId) {
		Instant now = clock.instant();
		return conceptStateRepository.findByUserId(userId).stream()
				.map(r -> new ConceptState(r.getConceptKey(), r.getKind(), r.getSkillKey(), r.weaknessAt(now), r.getAttempts(),
						r.getReps(), r.getLapses(), r.getIntervalDays(), r.getDueAt(), r.getLastSeenAt()))
				.toList();
	}

	@Override
	public List<SkillWeakness> topWeakSkills(Long userId, int n, int minAttempts) {
		Instant now = clock.instant();
		List<UserSkillState> rows = skillStateRepository.findByUserId(userId);
		Set<String> leaves = leafKeys(rows.stream().map(UserSkillState::getSkillKey).toList());
		return rows.stream()
				.filter(r -> leaves.contains(r.getSkillKey()) && r.getAttempts() >= minAttempts)
				.map(r -> new SkillWeakness(r.getSkillKey(), r.weaknessAt(now), r.confidenceAt(now), r.getAttempts(),
						r.getLastSeenAt()))
				.sorted(Comparator.comparingDouble(SkillWeakness::weakness).reversed())
				.limit(Math.max(0, n))
				.toList();
	}

	@Override
	public Map<String, Double> skillWeights(Long userId, Collection<String> skillKeys) {
		Instant now = clock.instant();
		Map<String, Double> weights = new HashMap<>();
		for (String key : skillKeys) {
			weights.put(key, WeaknessParams.PRIOR_MEAN);
		}
		if (!skillKeys.isEmpty()) {
			for (UserSkillState row : skillStateRepository.findByUserIdAndSkillKeyIn(userId, skillKeys)) {
				weights.put(row.getSkillKey(), row.weaknessAt(now));
			}
		}
		return weights;
	}

	@Override
	public List<ConceptWeakness> weakConcepts(Long userId, String kind, String skillKeyPrefix, int n) {
		Instant now = clock.instant();
		List<UserConceptState> rows = kind != null
				? conceptStateRepository.findByUserIdAndKind(userId, kind)
				: conceptStateRepository.findByUserId(userId);
		return rows.stream()
				.filter(r -> r.getAttempts() > 0)
				.filter(r -> skillKeyPrefix == null || r.getSkillKey().equals(skillKeyPrefix)
						|| r.getSkillKey().startsWith(skillKeyPrefix + "."))
				.map(r -> new ConceptWeakness(r.getConceptKey(), r.getKind(), r.getSkillKey(), r.weaknessAt(now),
						r.getAttempts(), r.getDueAt()))
				.sorted(Comparator.comparingDouble(ConceptWeakness::weakness).reversed())
				.limit(Math.max(0, n))
				.toList();
	}

	@Override
	public List<ConfusedConcept> confusedConceptsFor(Long userId, String conceptKey, int n) {
		Instant now = clock.instant();
		Map<String, double[]> byOther = new HashMap<>();
		for (UserConfusion c : confusionRepository.findByUserIdAndExpectedKeyOrUserIdAndChosenKey(
				userId, conceptKey, userId, conceptKey)) {
			String other = c.getExpectedKey().equals(conceptKey) ? c.getChosenKey() : c.getExpectedKey();
			double[] acc = byOther.computeIfAbsent(other, k -> new double[2]);
			acc[0] += c.strengthAt(now);
			acc[1] += c.getHitCount();
		}
		return byOther.entrySet().stream()
				.map(e -> new ConfusedConcept(e.getKey(), e.getValue()[0], (int) e.getValue()[1]))
				.sorted(Comparator.comparingDouble(ConfusedConcept::strength).reversed())
				.limit(Math.max(0, n))
				.toList();
	}

	@Override
	public List<DueConcept> dueItems(Long userId, Instant now, int n) {
		if (n <= 0) {
			return List.of();
		}
		return conceptStateRepository.findByUserIdAndAttemptsGreaterThanAndDueAtLessThanEqualOrderByDueAtAsc(userId, 0, now, PageRequest.of(0, n))
				.stream()
				.map(r -> new DueConcept(r.getConceptKey(), r.getKind(), r.getSkillKey(), r.getDueAt(), r.getIntervalDays(),
						r.getEase(), r.getReps(), r.getLapses()))
				.toList();
	}

	@Override
	public Set<String> recentlySeenItemRefs(Long userId, Instant since) {
		return new HashSet<>(answerLogRepository.findItemRefsSince(userId, since));
	}

	/** Keys that are nobody's parent within the given set. */
	static Set<String> leafKeys(Collection<String> keys) {
		Set<String> parents = new HashSet<>();
		for (String key : keys) {
			parents.addAll(SkillKeys.ancestors(key));
		}
		Set<String> leaves = new HashSet<>(keys);
		leaves.removeAll(parents);
		return leaves;
	}
}
