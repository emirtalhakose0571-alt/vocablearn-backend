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
@RequestMapping("/api/modals/translation-quiz")
@RequiredArgsConstructor
public class ModalTranslationQuizController {

	private final ModalTranslationQuizService modalTranslationQuizService;

	@GetMapping
	public ExerciseDto generate(
			@RequestParam(defaultValue = "10") int count,
			@AuthenticationPrincipal AppUserPrincipal principal) {
		return modalTranslationQuizService.generate(principal.getId(), count);
	}

	@PostMapping("/submit")
	public ExerciseResultDto submit(
			@RequestBody ExerciseSubmissionDto submission,
			@AuthenticationPrincipal AppUserPrincipal principal) {
		return modalTranslationQuizService.submit(principal.getId(), submission);
	}
}
