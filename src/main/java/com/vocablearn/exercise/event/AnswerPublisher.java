package com.vocablearn.exercise.event;

import com.vocablearn.core.exception.BadRequestException;
import com.vocablearn.core.learning.ExerciseType;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** Small helper so every producer publishes the same way (and skips empty outcome lists). */
@Component
@RequiredArgsConstructor
public class AnswerPublisher {

	/** Upper bound on graded items per submit; real exercises stay far below it. */
	static final int MAX_OUTCOMES = 500;

	private final ApplicationEventPublisher eventPublisher;
	private final Clock clock;

	public void publish(Long userId, AnswerSource source, ExerciseType type, List<ItemOutcome> outcomes) {
		if (userId == null || outcomes.isEmpty()) {
			return;
		}
		if (outcomes.size() > MAX_OUTCOMES) {
			throw new BadRequestException("Too many answers in one submission (max " + MAX_OUTCOMES + ")");
		}
		eventPublisher.publishEvent(new ExerciseAnsweredEvent(userId, source, type, clock.instant(), outcomes));
	}
}
