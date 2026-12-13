package com.vocablearn.exercise.engine;

import com.vocablearn.core.exception.BadRequestException;
import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.core.learning.Learnable;
import com.vocablearn.exercise.dto.ExerciseAnswerDto;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseItemDto;
import com.vocablearn.exercise.dto.ExerciseItemResultDto;
import com.vocablearn.exercise.dto.ExerciseOptionDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.dto.MatchAnswerDto;
import com.vocablearn.exercise.dto.MatchPairItemDto;
import com.vocablearn.exercise.dto.TypingAnswerDto;
import com.vocablearn.exercise.event.ConceptRef;
import com.vocablearn.exercise.event.ItemOutcome;
import com.vocablearn.exercise.session.ExerciseSession;
import com.vocablearn.exercise.session.ExerciseSessionService;
import com.vocablearn.exercise.session.IssuedItem;
import com.vocablearn.exercise.session.IssuedOption;
import com.vocablearn.exercise.session.SessionPayload;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Puts the per-passage / per-category games (multiple choice, flashcards,
 * matching, typing) on server-issued sessions, like the category quizzes.
 *
 * <p>The generators still use "correct option id = item id". {@link #issue}
 * keeps that key server-side and gives the client opaque ids ({@code q1..},
 * {@code o1..}, {@code l1..}/{@code r1..}), so the right answer can no longer
 * be read off the payload. {@link #submit} translates the opaque ids back,
 * grades with the normal {@link ExerciseGrader}, and builds the analysis
 * outcomes from the server's own record.
 *
 * <p>A session may be answered in several requests (a matching round, one
 * flashcard, one typing attempt). Only the <em>first</em> answer to an item
 * counts toward the score and the error analysis; later answers (typing
 * retries, "try again") are graded for feedback only.
 */
@Component
@RequiredArgsConstructor
public class IssuedGameSupport {

	static final Duration TTL = Duration.ofHours(3);
	/** Matching pairs per round; the client shows the lists in chunks of this size. */
	public static final int MATCH_ROUND_SIZE = 6;
	static final int MAX_ANSWERS_PER_REQUEST = 200;

	/** One submit: the result for the answers in this request, plus what counts for analysis. */
	public record Submitted(ExerciseResultDto result, List<ItemOutcome> firstOutcomes, boolean completedNow,
			int totalItems, int correctItems) {
	}

	private final ExerciseSessionService sessionService;
	private final ExerciseGraderFactory graderFactory;

	public static String purpose(String source, ExerciseType type) {
		return source + ":" + type.name();
	}

	public ExerciseDto issue(Long userId, String purpose, long scopeId, ExerciseType type, ExerciseDto generated,
			List<? extends Learnable> items) {
		Map<String, Learnable> byId = index(items);
		SessionPayload payload = new SessionPayload();
		ExerciseDto publicDto;
		if (type == ExerciseType.MATCHING) {
			publicDto = issueMatching(payload, generated);
		} else {
			List<ExerciseItemDto> publicItems = new ArrayList<>();
			int k = 0;
			for (ExerciseItemDto item : generated.items()) {
				String itemId = "q" + (++k);
				IssuedItem issued = new IssuedItem();
				issued.setItemId(itemId);
				issued.setType(type.name());
				issued.setPrompt(item.prompt());
				issued.setExpectedRef(item.itemId());
				List<ExerciseOptionDto> publicOptions = new ArrayList<>();
				int o = 0;
				for (ExerciseOptionDto option : item.options()) {
					String optionId = "o" + (++o);
					issued.getOptions().add(new IssuedOption(optionId, option.text(), null, null, option.optionId(), null));
					publicOptions.add(new ExerciseOptionDto(optionId, option.text()));
					if (option.optionId().equals(item.itemId())) {
						issued.setCorrectOptionId(optionId);
					}
				}
				if (type == ExerciseType.TYPING) {
					Learnable learnable = byId.get(item.itemId());
					issued.setCorrectOptionId(learnable == null ? "" : ExerciseSupport.primaryTerm(learnable.getTerm()));
				}
				payload.getItems().add(issued);
				publicItems.add(new ExerciseItemDto(itemId, item.prompt(), publicOptions));
			}
			publicDto = ExerciseDto.ofItems(generated.exerciseType(), publicItems);
		}
		ExerciseSession session = sessionService.create(userId, purpose, scopeId, payload, TTL, payload.getItems().size(), 0);
		return publicDto.withSession(session.getId().toString(), publicDto.items());
	}

	/** Left items keep their order; right items are shuffled within each round so rounds stay self-contained. */
	private static ExerciseDto issueMatching(SessionPayload payload, ExerciseDto generated) {
		List<MatchPairItemDto> left = generated.matchLeftItems();
		Map<String, MatchPairItemDto> rightById = new HashMap<>();
		for (MatchPairItemDto r : generated.matchRightItems()) {
			rightById.put(r.id(), r);
		}
		List<MatchPairItemDto> publicLeft = new ArrayList<>();
		List<MatchPairItemDto> publicRight = new ArrayList<>();
		int r = 0;
		for (int start = 0; start < left.size(); start += MATCH_ROUND_SIZE) {
			List<MatchPairItemDto> roundRight = new ArrayList<>();
			for (int i = start; i < Math.min(left.size(), start + MATCH_ROUND_SIZE); i++) {
				MatchPairItemDto l = left.get(i);
				MatchPairItemDto right = rightById.get(l.id());
				String leftId = "l" + (i + 1);
				String rightId = "r" + (++r);
				IssuedItem issued = new IssuedItem();
				issued.setItemId(leftId);
				issued.setType(ExerciseType.MATCHING.name());
				issued.setPrompt(l.text());
				issued.setExpectedRef(l.id());
				issued.setCorrectOptionId(rightId);
				issued.getOptions().add(new IssuedOption(rightId, right == null ? "" : right.text(), null, null, l.id(), null));
				payload.getItems().add(issued);
				publicLeft.add(new MatchPairItemDto(leftId, l.text()));
				roundRight.add(new MatchPairItemDto(rightId, right == null ? "" : right.text()));
			}
			Collections.shuffle(roundRight);
			publicRight.addAll(roundRight);
		}
		return ExerciseDto.ofMatchPairs(generated.exerciseType(), publicLeft, publicRight);
	}

	public Submitted submit(Long userId, String purpose, long scopeId, ExerciseType type,
			ExerciseSubmissionDto submission, List<? extends Learnable> items, Function<Learnable, ConceptRef> refFor) {
		if (submission == null || submission.sessionId() == null || submission.sessionId().isBlank()) {
			throw new BadRequestException("sessionId is required");
		}
		ExerciseSession session = sessionService.loadOpen(userId, submission.sessionId(), purpose);
		if (session.getSeed() != scopeId) {
			throw new BadRequestException("Oturum bu içeriğe ait değil");
		}
		SessionPayload payload = sessionService.read(session);

		// opaque answers (last answer per item wins), validated against what was issued
		Map<String, String> answers = rawAnswers(type, submission);
		for (String itemId : answers.keySet()) {
			if (payload.item(itemId) == null) {
				throw new BadRequestException("Unknown item " + itemId);
			}
		}
		if (answers.size() > MAX_ANSWERS_PER_REQUEST) {
			throw new BadRequestException("Too many answers in one submission");
		}
		Map<String, IssuedOption> rightSide = new HashMap<>();
		if (type == ExerciseType.MATCHING) {
			payload.getItems().forEach(i -> i.getOptions().forEach(o -> rightSide.put(o.getOptionId(), o)));
		}

		// translate to the generators' id scheme (entity ids) and grade with the normal grader
		List<ExerciseAnswerDto> choice = new ArrayList<>();
		List<MatchAnswerDto> match = new ArrayList<>();
		List<TypingAnswerDto> typing = new ArrayList<>();
		for (Map.Entry<String, String> e : answers.entrySet()) {
			IssuedItem item = payload.item(e.getKey());
			String expected = item.getExpectedRef();
			String selected = e.getValue();
			switch (type) {
				case TYPING -> typing.add(new TypingAnswerDto(expected, selected));
				case MATCHING -> {
					IssuedOption right = selected == null ? null : rightSide.get(selected);
					if (selected != null && right == null) {
						throw new BadRequestException("Option " + selected + " was not offered");
					}
					match.add(new MatchAnswerDto(expected, right == null ? "" : right.getRef()));
				}
				default -> {
					IssuedOption option = selected == null ? null : item.option(selected);
					if (option == null) {
						throw new BadRequestException("Option " + selected + " was not offered for " + item.getItemId());
					}
					choice.add(new ExerciseAnswerDto(expected, option.getRef()));
				}
			}
		}
		ExerciseSubmissionDto translated = new ExerciseSubmissionDto(choice, match, typing);
		List<Learnable> learnables = new ArrayList<>(items);
		ExerciseResultDto graded = graderFactory.get(type).grade(learnables, translated);

		// back to opaque ids; first answers feed the score and the analysis
		Map<String, ExerciseItemResultDto> gradedByEntity = new HashMap<>();
		graded.itemResults().forEach(r -> gradedByEntity.put(r.itemId(), r));
		List<ExerciseItemResultDto> publicResults = new ArrayList<>();
		List<ExerciseItemResultDto> firstResults = new ArrayList<>();
		int correct = 0;
		for (String itemId : answers.keySet()) {
			IssuedItem item = payload.item(itemId);
			ExerciseItemResultDto r = gradedByEntity.get(item.getExpectedRef());
			boolean ok = r != null && r.correct();
			if (ok) {
				correct++;
			}
			publicResults.add(new ExerciseItemResultDto(itemId, ok, item.getCorrectOptionId()));
			if (item.getAnsweredAt() == null) {
				item.setAnsweredAt(sessionService.now());
				item.setCorrect(ok);
				item.setSelected(OutcomeBuilder.truncate(answers.get(itemId)));
				firstResults.add(new ExerciseItemResultDto(item.getExpectedRef(), ok, item.getExpectedRef()));
			}
		}
		List<ItemOutcome> outcomes = OutcomeBuilder.build(items, type, translated, firstResults, refFor);

		long answered = payload.getItems().stream().filter(i -> i.getAnsweredAt() != null).count();
		int totalCorrect = (int) payload.getItems().stream().filter(i -> Boolean.TRUE.equals(i.getCorrect())).count();
		boolean completedNow = session.getCompletedAt() == null && answered == payload.getItems().size();
		session.setAnsweredCount((int) answered);
		session.setCorrectCount(totalCorrect);
		if (completedNow) {
			session.setCompletedAt(sessionService.now());
		}
		sessionService.write(session, payload);
		sessionService.save(session);

		int total = publicResults.size();
		int percentage = total == 0 ? 0 : Math.round(correct * 100f / total);
		return new Submitted(new ExerciseResultDto(correct, total, percentage, publicResults), outcomes, completedNow,
				payload.getItems().size(), totalCorrect);
	}

	private static Map<String, String> rawAnswers(ExerciseType type, ExerciseSubmissionDto submission) {
		Map<String, String> raw = new LinkedHashMap<>();
		switch (type) {
			case TYPING -> {
				if (submission.typingAnswers() != null) {
					for (TypingAnswerDto a : submission.typingAnswers()) {
						if (a != null && a.itemId() != null) {
							raw.put(a.itemId(), a.typedText() == null ? "" : a.typedText());
						}
					}
				}
			}
			case MATCHING -> {
				if (submission.matchAnswers() != null) {
					for (MatchAnswerDto a : submission.matchAnswers()) {
						if (a != null && a.leftId() != null) {
							raw.put(a.leftId(), a.rightId());
						}
					}
				}
			}
			default -> {
				if (submission.answers() != null) {
					for (ExerciseAnswerDto a : submission.answers()) {
						if (a != null && a.itemId() != null) {
							raw.put(a.itemId(), a.selectedOptionId());
						}
					}
				}
			}
		}
		return raw;
	}

	private static Map<String, Learnable> index(List<? extends Learnable> items) {
		Map<String, Learnable> byId = new HashMap<>();
		for (Learnable l : items) {
			byId.put(l.getLearnableId().toString(), l);
		}
		return byId;
	}
}
