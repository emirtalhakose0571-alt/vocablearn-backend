package com.vocablearn.exercise.categoryquiz;

import com.vocablearn.content.conjunction.ConjunctionEntry;
import com.vocablearn.content.conjunction.ConjunctionEntryRepository;
import com.vocablearn.core.learning.ConceptKeys;
import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.core.learning.SkillKeys;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import com.vocablearn.exercise.engine.CategoryQuizGenerator;
import com.vocablearn.exercise.event.AnswerPublisher;
import com.vocablearn.exercise.event.AnswerSource;
import com.vocablearn.exercise.event.ConceptRef;
import com.vocablearn.exercise.passage.ExerciseServiceImpl;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * No attempt row is stored here, unlike {@link ExerciseServiceImpl} --
 * this cross-category quiz is a practice tool rather than something tied to
 * a single passage/category's progress tracking schema. Answers are still
 * published as an event so the analysis module can learn from them.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ConjunctionCategoryQuizServiceImpl implements ConjunctionCategoryQuizService {

	private final ConjunctionEntryRepository conjunctionEntryRepository;
	private final CategoryQuizGenerator categoryQuizGenerator;
	private final AnswerPublisher answerPublisher;
	private final IssuedQuizSupport issuedQuizSupport;

	@Override
	public ExerciseDto generate(Long userId, int questionCount) {
		questionCount = IssuedQuizSupport.clampCount(questionCount);
		return issuedQuizSupport.issue(userId, AnswerSource.CONJUNCTION_CATEGORY_QUIZ, categoryQuizGenerator.generate(conjunctionEntryRepository.findAll(), questionCount));
	}

	@Override
	@Transactional
	public ExerciseResultDto submit(Long userId, ExerciseSubmissionDto submission) {
		IssuedQuizSupport.Graded graded = issuedQuizSupport.grade(userId, AnswerSource.CONJUNCTION_CATEGORY_QUIZ, submission);
		Map<Long, ConjunctionEntry> entriesById = conjunctionEntryRepository.findAllById(CategoryQuizOutcomes.referencedIds(graded.items())).stream()
				.collect(Collectors.toMap(ConjunctionEntry::getId, Function.identity()));
		answerPublisher.publish(userId, AnswerSource.CONJUNCTION_CATEGORY_QUIZ, ExerciseType.MULTIPLE_CHOICE,
				CategoryQuizOutcomes.build(graded.items(), entriesById, entry -> new ConceptRef(
						ConceptKeys.conjunction(entry.getId()), SkillKeys.conjunctionCategory(entry.getCategory().getId()))));
		return graded.result();
	}
}
