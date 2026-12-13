package com.vocablearn.exercise.conjunction;

import com.vocablearn.core.learning.ExerciseType;
import com.vocablearn.core.security.AppUserPrincipal;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/conjunctions/{categoryId}/exercises")
@RequiredArgsConstructor
public class ConjunctionExerciseController {

	private final ConjunctionExerciseService conjunctionExerciseService;

	@GetMapping("/{type}")
	public ExerciseDto generate(@PathVariable Long categoryId, @PathVariable ExerciseType type,
			@AuthenticationPrincipal AppUserPrincipal principal) {
		return conjunctionExerciseService.generate(principal.getId(), categoryId, type);
	}

	@PostMapping("/{type}/submit")
	public ExerciseResultDto submit(
			@PathVariable Long categoryId,
			@PathVariable ExerciseType type,
			@RequestBody ExerciseSubmissionDto submission,
			@AuthenticationPrincipal AppUserPrincipal principal) {
		return conjunctionExerciseService.submit(principal.getId(), categoryId, type, submission);
	}
}
