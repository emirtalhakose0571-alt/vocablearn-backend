package com.vocablearn.exercise.quiz;

import com.vocablearn.core.security.AppUserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/quizzes/{quizSetId}/answers")
@RequiredArgsConstructor
public class QuizAnswerController {

	private final QuizAnswerService quizAnswerService;

	@PostMapping
	public QuizAnswerSubmissionResultDto submit(
			@PathVariable Long quizSetId,
			@RequestBody QuizAnswerSubmissionDto submission,
			@AuthenticationPrincipal AppUserPrincipal principal) {
		return quizAnswerService.submit(principal.getId(), quizSetId, submission);
	}
}
