package com.vocablearn.analysis;

import com.vocablearn.core.security.AppUserPrincipal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Error analysis read API for the current user (dashboard). */
@RestController
@AnalysisModule
@RequestMapping("/api/analysis")
@RequiredArgsConstructor
public class WeaknessController {

	private static final int MAX_LIMIT = 100;

	private final WeaknessReportService weaknessReportService;

	@GetMapping("/weaknesses")
	public List<SkillWeaknessDto> weaknesses(
			@AuthenticationPrincipal AppUserPrincipal principal,
			@RequestParam(defaultValue = "10") int limit,
			@RequestParam(defaultValue = "3") int minAttempts) {
		return weaknessReportService.weakestSkills(principal.getId(), clamp(limit), Math.max(0, minAttempts));
	}

	@GetMapping("/skills")
	public List<SkillWeaknessDto> skills(@AuthenticationPrincipal AppUserPrincipal principal) {
		return weaknessReportService.skillTree(principal.getId());
	}

	@GetMapping("/concepts/weak")
	public List<ConceptWeaknessDto> weakConcepts(
			@AuthenticationPrincipal AppUserPrincipal principal,
			@RequestParam(required = false) String kind,
			@RequestParam(required = false) String skillKey,
			@RequestParam(defaultValue = "20") int limit) {
		return weaknessReportService.weakConcepts(principal.getId(), kind, skillKey, clamp(limit));
	}

	@GetMapping("/confusions")
	public List<ConfusionDto> confusions(
			@AuthenticationPrincipal AppUserPrincipal principal,
			@RequestParam(required = false) String kind,
			@RequestParam(defaultValue = "20") int limit) {
		return weaknessReportService.confusions(principal.getId(), kind, clamp(limit));
	}

	private static int clamp(int limit) {
		return Math.max(1, Math.min(MAX_LIMIT, limit));
	}
}
