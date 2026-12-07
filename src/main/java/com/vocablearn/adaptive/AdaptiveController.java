package com.vocablearn.adaptive;

import com.vocablearn.adaptive.dto.AdaptiveSessionDto;
import com.vocablearn.adaptive.dto.AdaptiveSummaryDto;
import com.vocablearn.adaptive.dto.AnswerRequestDto;
import com.vocablearn.adaptive.dto.AnswerResultDto;
import com.vocablearn.adaptive.dto.CreateSessionRequestDto;
import com.vocablearn.core.security.AppUserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Kişisel çalışma: weakness-driven study sessions with server-side grading. */
@RestController
@AdaptiveModule
@RequestMapping("/api/adaptive")
@RequiredArgsConstructor
public class AdaptiveController {

	private final AdaptiveSessionService service;

	@PostMapping("/sessions")
	public AdaptiveSessionDto create(
			@RequestBody(required = false) CreateSessionRequestDto request,
			@AuthenticationPrincipal AppUserPrincipal principal) {
		return service.create(principal.getId(), request == null ? null : request.size());
	}

	@GetMapping("/sessions/{id}")
	public AdaptiveSessionDto get(@PathVariable String id, @AuthenticationPrincipal AppUserPrincipal principal) {
		return service.get(principal.getId(), id);
	}

	@PostMapping("/sessions/{id}/answers")
	public AnswerResultDto answer(
			@PathVariable String id,
			@RequestBody AnswerRequestDto request,
			@AuthenticationPrincipal AppUserPrincipal principal) {
		return service.answer(principal.getId(), id, request);
	}

	@GetMapping("/summary")
	public AdaptiveSummaryDto summary(@AuthenticationPrincipal AppUserPrincipal principal) {
		return service.summary(principal.getId());
	}
}
