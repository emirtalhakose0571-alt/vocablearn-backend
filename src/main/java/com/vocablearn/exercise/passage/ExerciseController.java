package com.vocablearn.exercise.passage;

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
@RequestMapping("/api/passages/{passageId}/exercises")
@RequiredArgsConstructor
public class ExerciseController {

	private final ExerciseService exerciseService;

	@GetMapping("/{type}")
	public ExerciseDto generate(@PathVariable Long passageId, @PathVariable ExerciseType type,
			@AuthenticationPrincipal AppUserPrincipal principal) {
		return exerciseService.generate(principal.getId(), passageId, type);
	}

	@PostMapping("/{type}/submit")
	public ExerciseResultDto submit(
			@PathVariable Long passageId,
			@PathVariable ExerciseType type,
			@RequestBody ExerciseSubmissionDto submission,
			@AuthenticationPrincipal AppUserPrincipal principal) {
		return exerciseService.submit(principal.getId(), passageId, type, submission);
	}
}
