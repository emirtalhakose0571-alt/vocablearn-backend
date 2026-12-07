package com.vocablearn.exercise.question;

import com.vocablearn.content.passage.ComprehensionQuestion;
import com.vocablearn.content.passage.ComprehensionQuestionRepository;
import com.vocablearn.core.auth.AppUserRepository;
import com.vocablearn.core.exception.BadRequestException;
import com.vocablearn.core.exception.ResourceNotFoundException;
import com.vocablearn.core.learning.SkillKeys;
import com.vocablearn.exercise.event.AnswerPublisher;
import com.vocablearn.exercise.event.AnswerSource;
import com.vocablearn.exercise.event.ItemOutcome;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class QuestionServiceImpl implements QuestionService {

	private final ComprehensionQuestionRepository comprehensionQuestionRepository;
	private final QuestionAttemptRepository questionAttemptRepository;
	private final AppUserRepository appUserRepository;
	private final AnswerPublisher answerPublisher;

	@Override
	public QuestionSubmissionResultDto submit(Long userId, Long passageId, QuestionSubmissionDto submission) {
		List<QuestionResultDto> results = new ArrayList<>();
		List<ItemOutcome> outcomes = new ArrayList<>();
		int correctCount = 0;

		for (QuestionAnswerDto answer : submission.answers()) {
			ComprehensionQuestion question = comprehensionQuestionRepository.findById(answer.questionId())
					.orElseThrow(() -> new ResourceNotFoundException("Question not found: " + answer.questionId()));
			if (!question.getPassage().getId().equals(passageId)) {
				throw new BadRequestException("Question " + answer.questionId() + " does not belong to passage " + passageId);
			}

			boolean correct = question.getCorrectOptionIndex() == answer.selectedOptionIndex();
			if (correct) {
				correctCount++;
			}

			QuestionAttempt attempt = questionAttemptRepository
					.findByUserIdAndQuestionId(userId, answer.questionId())
					.orElseGet(() -> {
						QuestionAttempt created = new QuestionAttempt();
						created.setUser(appUserRepository.getReferenceById(userId));
						created.setQuestion(question);
						return created;
					});
			attempt.setSelectedOptionIndex(answer.selectedOptionIndex());
			attempt.setCorrect(correct);
			attempt.setAnsweredAt(Instant.now());
			questionAttemptRepository.save(attempt);

			outcomes.add(new ItemOutcome(
					"cq:" + question.getId(),
					List.of(question.getQuestionType() != null
							? SkillKeys.reading(question.getQuestionType().name())
							: SkillKeys.READING),
					null,
					correct,
					null,
					String.valueOf(answer.selectedOptionIndex())));

			results.add(new QuestionResultDto(
					answer.questionId(), correct, answer.selectedOptionIndex(), question.getCorrectOptionIndex()));
		}

		answerPublisher.publish(userId, AnswerSource.PASSAGE_QUESTION, null, outcomes);

		return new QuestionSubmissionResultDto(results, correctCount, results.size());
	}
}
