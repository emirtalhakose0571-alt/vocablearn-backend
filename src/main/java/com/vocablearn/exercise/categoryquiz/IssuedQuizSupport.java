package com.vocablearn.exercise.categoryquiz;

import com.vocablearn.core.exception.BadRequestException;
import com.vocablearn.exercise.dto.ExerciseAnswerDto;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseItemDto;
import com.vocablearn.exercise.dto.ExerciseItemResultDto;
import com.vocablearn.exercise.dto.ExerciseOptionDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.event.AnswerSource;
import com.vocablearn.exercise.session.ExerciseSession;
import com.vocablearn.exercise.session.ExerciseSessionService;
import com.vocablearn.exercise.session.IssuedItem;
import com.vocablearn.exercise.session.IssuedOption;
import com.vocablearn.exercise.session.SessionPayload;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Puts the category quizzes on server-issued sessions. The generators still
 * use "item id = correct entry id"; {@link #issue} stores that key
 * server-side and hands the client opaque item ids {@code q1..qn}, and
 * {@link #grade} grades only what the server asked, against the stored key.
 */
@Component
@RequiredArgsConstructor
public class IssuedQuizSupport {

	static final Duration TTL = Duration.ofHours(2);
	static final int MIN_COUNT = 1;
	static final int MAX_COUNT = 30;

	/** One graded question: which entry was asked about and which one the user picked (null if unanswered). */
	public record GradedItem(String itemId, Long expectedEntryId, Long selectedEntryId, boolean correct) {
	}

	public record Graded(ExerciseResultDto result, List<GradedItem> items) {
	}

	private final ExerciseSessionService sessionService;

	static int clampCount(int count) {
		return Math.max(MIN_COUNT, Math.min(MAX_COUNT, count));
	}

	public ExerciseDto issue(Long userId, AnswerSource purpose, ExerciseDto generated) {
		SessionPayload payload = new SessionPayload();
		List<ExerciseItemDto> publicItems = new ArrayList<>();
		int k = 0;
		for (ExerciseItemDto item : generated.items()) {
			String itemId = "q" + (++k);
			IssuedItem issued = new IssuedItem();
			issued.setItemId(itemId);
			issued.setType("MULTIPLE_CHOICE");
			issued.setPrompt(item.prompt());
			issued.setCorrectOptionId(item.itemId());
			issued.setExpectedRef(item.itemId());
			for (ExerciseOptionDto option : item.options()) {
				issued.getOptions().add(new IssuedOption(option.optionId(), option.text(), null, null));
			}
			payload.getItems().add(issued);
			publicItems.add(new ExerciseItemDto(itemId, item.prompt(), item.options()));
		}
		ExerciseSession session = sessionService.create(userId, purpose.name(), 0L, payload, TTL, k, 0);
		return generated.withSession(session.getId().toString(), publicItems);
	}

	public Graded grade(Long userId, AnswerSource purpose, ExerciseSubmissionDto submission) {
		if (submission == null || submission.sessionId() == null || submission.sessionId().isBlank()) {
			throw new BadRequestException("sessionId is required");
		}
		ExerciseSession session = sessionService.loadOpen(userId, submission.sessionId(), purpose.name());
		if (session.getCompletedAt() != null) {
			throw new BadRequestException("Bu test zaten gönderildi");
		}
		SessionPayload payload = sessionService.read(session);

		Map<String, String> selectedByItem = new HashMap<>();
		if (submission.answers() != null) {
			for (ExerciseAnswerDto answer : submission.answers()) {
				if (answer != null && answer.itemId() != null) {
					selectedByItem.put(answer.itemId(), answer.selectedOptionId()); // last answer wins
				}
			}
		}

		List<ExerciseItemResultDto> results = new ArrayList<>();
		List<GradedItem> graded = new ArrayList<>();
		int correctCount = 0;
		for (IssuedItem item : payload.getItems()) {
			String selected = selectedByItem.get(item.getItemId());
			if (selected != null && item.option(selected) == null) {
				throw new BadRequestException("Option " + selected + " was not offered for " + item.getItemId());
			}
			boolean correct = selected != null && selected.equals(item.getCorrectOptionId());
			if (correct) {
				correctCount++;
			}
			item.setSelected(selected);
			item.setCorrect(correct);
			item.setAnsweredAt(sessionService.now());
			results.add(new ExerciseItemResultDto(item.getItemId(), correct, item.getCorrectOptionId()));
			if (selected != null) {
				graded.add(new GradedItem(item.getItemId(), parse(item.getExpectedRef()), parse(selected), correct));
			}
		}

		session.setAnsweredCount(graded.size());
		session.setCorrectCount(correctCount);
		session.setCompletedAt(sessionService.now());
		sessionService.write(session, payload);
		sessionService.save(session);

		int total = results.size();
		int percentage = total == 0 ? 0 : Math.round(correctCount * 100f / total);
		return new Graded(new ExerciseResultDto(correctCount, total, percentage, results), graded);
	}

	private static Long parse(String value) {
		try {
			return value == null ? null : Long.valueOf(value);
		} catch (NumberFormatException e) {
			return null;
		}
	}
}
