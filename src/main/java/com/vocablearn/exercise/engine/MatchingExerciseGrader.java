package com.vocablearn.exercise.engine;

import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.core.learning.Learnable;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class MatchingExerciseGrader implements ExerciseGrader {

	@Override
	public ExerciseType supports() {
		return ExerciseType.MATCHING;
	}

	@Override
	public ExerciseResultDto grade(List<Learnable> items, ExerciseSubmissionDto submission) {
		return IdEqualityGrading.gradeMatches(submission.matchAnswers());
	}
}
