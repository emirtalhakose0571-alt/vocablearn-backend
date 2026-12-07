package com.vocablearn.analysis;

import com.vocablearn.analysis.ConceptCatalog.ConceptLabel;
import com.vocablearn.core.learning.SkillKeys;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Builds the dashboard views (labels, tree, merged confusion pairs) on top of the stored state. */
@Service
@AnalysisModule
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WeaknessReportService {

	private final UserSkillStateRepository skillStateRepository;
	private final UserConceptStateRepository conceptStateRepository;
	private final UserConfusionRepository confusionRepository;
	private final SkillCatalog skillCatalog;
	private final ConceptCatalog conceptCatalog;
	private final Clock clock;

	public List<SkillWeaknessDto> weakestSkills(Long userId, int limit, int minAttempts) {
		Instant now = clock.instant();
		List<UserSkillState> rows = skillStateRepository.findByUserId(userId);
		Set<String> leaves = WeaknessQueryServiceImpl.leafKeys(rows.stream().map(UserSkillState::getSkillKey).toList());
		List<UserSkillState> picked = rows.stream()
				.filter(r -> leaves.contains(r.getSkillKey()) && r.getAttempts() >= minAttempts)
				.sorted(Comparator.comparingDouble((UserSkillState r) -> r.weaknessAt(now)).reversed())
				.limit(Math.max(0, limit))
				.toList();
		Set<String> keys = new HashSet<>();
		for (UserSkillState r : picked) {
			keys.add(r.getSkillKey());
			String parent = SkillKeys.parent(r.getSkillKey());
			if (parent != null) {
				keys.add(parent);
			}
		}
		Map<String, String> labels = skillCatalog.labels(keys);
		return picked.stream().map(r -> toDto(r, labels, now, null)).toList();
	}

	/** Every skill row of the user as a forest, roots first (vocab, conj, modal, grammar, reading, exam). */
	public List<SkillWeaknessDto> skillTree(Long userId) {
		Instant now = clock.instant();
		List<UserSkillState> rows = skillStateRepository.findByUserId(userId);
		Map<String, UserSkillState> byKey = new LinkedHashMap<>();
		rows.stream().sorted(Comparator.comparing(UserSkillState::getSkillKey)).forEach(r -> byKey.put(r.getSkillKey(), r));
		Map<String, String> labels = skillCatalog.labels(byKey.keySet());
		Map<String, List<String>> childrenOf = new HashMap<>();
		List<String> roots = new ArrayList<>();
		for (String key : byKey.keySet()) {
			String parent = SkillKeys.parent(key);
			if (parent != null && byKey.containsKey(parent)) {
				childrenOf.computeIfAbsent(parent, k -> new ArrayList<>()).add(key);
			} else {
				roots.add(key);
			}
		}
		return roots.stream().map(key -> buildNode(key, byKey, childrenOf, labels, now)).toList();
	}

	private SkillWeaknessDto buildNode(String key, Map<String, UserSkillState> byKey, Map<String, List<String>> childrenOf,
			Map<String, String> labels, Instant now) {
		List<SkillWeaknessDto> children = childrenOf.getOrDefault(key, List.of()).stream()
				.map(child -> buildNode(child, byKey, childrenOf, labels, now))
				.sorted(Comparator.comparingDouble(SkillWeaknessDto::weakness).reversed())
				.toList();
		return toDto(byKey.get(key), labels, now, children);
	}

	public List<ConceptWeaknessDto> weakConcepts(Long userId, String kind, String skillKeyPrefix, int limit) {
		Instant now = clock.instant();
		List<UserConceptState> rows = (kind != null
				? conceptStateRepository.findByUserIdAndKind(userId, kind)
				: conceptStateRepository.findByUserId(userId)).stream()
				.filter(r -> r.getAttempts() > 0)
				.filter(r -> skillKeyPrefix == null || r.getSkillKey().equals(skillKeyPrefix)
						|| r.getSkillKey().startsWith(skillKeyPrefix + "."))
				.sorted(Comparator.comparingDouble((UserConceptState r) -> r.weaknessAt(now)).reversed())
				.limit(Math.max(0, limit))
				.toList();
		Map<String, ConceptLabel> conceptLabels = conceptCatalog.labels(rows.stream().map(UserConceptState::getConceptKey).toList());
		Map<String, String> skillLabels = skillCatalog.labels(rows.stream().map(UserConceptState::getSkillKey).toList());
		return rows.stream().map(r -> {
			double weakness = r.weaknessAt(now);
			ConceptLabel label = conceptLabels.get(r.getConceptKey());
			return new ConceptWeaknessDto(r.getConceptKey(), r.getKind(), label.term(), label.meaning(), r.getSkillKey(),
					skillLabels.get(r.getSkillKey()), WeaknessMath.displayScore(weakness), weakness,
					WeaknessMath.status(r.getAttempts(), weakness), r.getAttempts(), r.getCorrectCount(),
					r.getIncorrectCount(), r.getDueAt(), r.getLastSeenAt());
		}).toList();
	}

	public List<ConfusionDto> confusions(Long userId, String kind, int limit) {
		Instant now = clock.instant();
		Map<String, PairAcc> pairs = new HashMap<>();
		for (UserConfusion c : confusionRepository.findByUserId(userId)) {
			if (kind != null && !kind.equals(c.getKind())) {
				continue;
			}
			boolean ordered = c.getExpectedKey().compareTo(c.getChosenKey()) <= 0;
			String a = ordered ? c.getExpectedKey() : c.getChosenKey();
			String b = ordered ? c.getChosenKey() : c.getExpectedKey();
			PairAcc acc = pairs.computeIfAbsent(a + "|" + b, k -> new PairAcc(c.getKind(), a, b));
			acc.strength += c.strengthAt(now);
			acc.count += c.getHitCount();
			if (ordered) {
				acc.aExpected += c.getHitCount();
			} else {
				acc.bExpected += c.getHitCount();
			}
			if (acc.lastAt == null || c.getLastAt().isAfter(acc.lastAt)) {
				acc.lastAt = c.getLastAt();
			}
		}
		List<PairAcc> top = pairs.values().stream()
				.sorted(Comparator.comparingDouble((PairAcc p) -> p.strength).reversed())
				.limit(Math.max(0, limit))
				.toList();
		Set<String> conceptKeys = new HashSet<>();
		top.forEach(p -> {
			conceptKeys.add(p.a);
			conceptKeys.add(p.b);
		});
		Map<String, ConceptLabel> labels = conceptCatalog.labels(conceptKeys);
		Map<String, String> skillOf = new HashMap<>();
		for (UserConceptState s : conceptStateRepository.findByUserId(userId)) {
			if (conceptKeys.contains(s.getConceptKey())) {
				skillOf.put(s.getConceptKey(), s.getSkillKey());
			}
		}
		Map<String, String> skillLabels = skillCatalog.labels(new HashSet<>(skillOf.values()));
		return top.stream().map(p -> new ConfusionDto(p.kind, side(p.a, labels, skillOf, skillLabels),
				side(p.b, labels, skillOf, skillLabels), p.strength, p.count, p.aExpected, p.bExpected, p.lastAt))
				.toList();
	}

	private static ConfusionDto.Side side(String key, Map<String, ConceptLabel> labels, Map<String, String> skillOf,
			Map<String, String> skillLabels) {
		ConceptLabel label = labels.get(key);
		String skill = skillOf.get(key);
		return new ConfusionDto.Side(key, label.term(), label.meaning(), skill != null ? skillLabels.get(skill) : null);
	}

	private static SkillWeaknessDto toDto(UserSkillState r, Map<String, String> labels, Instant now,
			List<SkillWeaknessDto> children) {
		double weakness = r.weaknessAt(now);
		String parent = SkillKeys.parent(r.getSkillKey());
		return new SkillWeaknessDto(r.getSkillKey(), labels.getOrDefault(r.getSkillKey(), r.getSkillKey()), parent,
				parent != null ? labels.getOrDefault(parent, parent) : null, WeaknessMath.displayScore(weakness), weakness,
				r.confidenceAt(now), WeaknessMath.status(r.getAttempts(), weakness), r.getAttempts(), r.getCorrectCount(),
				r.getIncorrectCount(), r.getLastSeenAt(), r.getLastWrongAt(), children);
	}

	private static final class PairAcc {
		final String kind;
		final String a;
		final String b;
		double strength;
		int count;
		int aExpected;
		int bExpected;
		Instant lastAt;

		PairAcc(String kind, String a, String b) {
			this.kind = kind;
			this.a = a;
			this.b = b;
		}
	}
}
