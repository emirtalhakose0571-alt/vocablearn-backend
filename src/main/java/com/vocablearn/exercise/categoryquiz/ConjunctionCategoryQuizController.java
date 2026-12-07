package com.vocablearn.exercise.categoryquiz;

import com.vocablearn.core.security.AppUserPrincipal;
import com.vocablearn.exercise.dto.ExerciseDto;
import com.vocablearn.exercise.dto.ExerciseResultDto;
import com.vocablearn.exercise.dto.ExerciseSubmissionDto;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/conjunctions/category-quiz")
@RequiredArgsConstructor
public class ConjunctionCategoryQuizController {

	private final ConjunctionCategoryQuizService conjunctionCategoryQuizService;

	@GetMapping
	public ExerciseDto generate(
			@RequestParam(defaultValue = "10") int count,
			@AuthenticationPrincipal AppUserPrincipal principal) {
		return conjunctionCategoryQuizService.generate(principal.getId(), count);
	}

	@PostMapping("/submit")
	public ExerciseResultDto submit(
			@RequestBody ExerciseSubmissionDto submission,
			@AuthenticationPrincipal AppUserPrincipal principal) {
		return conjunctionCategoryQuizService.submit(principal.getId(), submission);
	}
}
