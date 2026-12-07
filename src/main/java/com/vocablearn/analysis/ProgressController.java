package com.vocablearn.analysis;

import com.vocablearn.core.security.AppUserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@AnalysisModule
@RequestMapping("/api/progress")
@RequiredArgsConstructor
public class ProgressController {

	private final ProgressService progressService;

	@GetMapping("/me")
	public ProgressDto getMyProgress(@AuthenticationPrincipal AppUserPrincipal principal) {
		return progressService.getProgress(principal.getId());
	}
}
