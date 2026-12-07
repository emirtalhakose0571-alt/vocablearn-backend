package com.vocablearn.adaptive;

import com.vocablearn.analysis.WeaknessQueryService.ConceptState;
import com.vocablearn.analysis.WeaknessQueryService.ConfusedConcept;
import com.vocablearn.analysis.WeaknessQueryService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** What the planner and distractor selector know about one user, loaded once per session. */
public final class UserContext {

	private final Long userId;
	private final Map<String, ConceptState> states;
	private final Function<String, List<ConfusedConcept>> confusionLookup;
	private final Map<String, List<ConfusedConcept>> confusionCache = new HashMap<>();

	public UserContext(Long userId, List<ConceptState> states, Function<String, List<ConfusedConcept>> confusionLookup) {
		this.userId = userId;
		this.states = new HashMap<>();
		for (ConceptState s : states) {
			this.states.put(s.conceptKey(), s);
		}
		this.confusionLookup = confusionLookup;
	}

	public static UserContext load(Long userId, WeaknessQueryService queries) {
		return new UserContext(userId, queries.conceptStates(userId), key -> queries.confusedConceptsFor(userId, key, 6));
	}

	public static UserContext empty() {
		return new UserContext(null, List.of(), key -> List.of());
	}

	public Long userId() {
		return userId;
	}

	public ConceptState state(String conceptKey) {
		return states.get(conceptKey);
	}

	public Map<String, ConceptState> states() {
		return states;
	}

	public double weakness(String conceptKey) {
		ConceptState s = states.get(conceptKey);
		return s == null ? AdaptiveParams.PRIOR : s.weakness();
	}

	public boolean answeredBefore(String conceptKey) {
		ConceptState s = states.get(conceptKey);
		return s != null && s.attempts() > 0;
	}

	public List<ConfusedConcept> confusers(String conceptKey) {
		return confusionCache.computeIfAbsent(conceptKey, confusionLookup);
	}
}
