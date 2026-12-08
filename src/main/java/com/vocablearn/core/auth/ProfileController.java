package com.vocablearn.core.auth;

import com.vocablearn.core.security.AppUserPrincipal;
import com.vocablearn.core.security.CookieUtil;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/profile")
@RequiredArgsConstructor
public class ProfileController {

	private final ProfileService profileService;
	private final CookieUtil cookieUtil;

	@GetMapping
	public ProfileDto get(@AuthenticationPrincipal AppUserPrincipal principal) {
		return profileService.get(principal.getId());
	}

	@PutMapping
	public ProfileDto update(@AuthenticationPrincipal AppUserPrincipal principal,
			@Valid @RequestBody UpdateProfileRequestDto request, HttpServletResponse response) {
		ProfileService.UpdateResult result = profileService.update(principal.getId(), request);
		if (result.newToken() != null) {
			cookieUtil.setAuthCookie(response, result.newToken());
		}
		return result.profile();
	}

	@PostMapping("/password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void changePassword(@AuthenticationPrincipal AppUserPrincipal principal,
			@Valid @RequestBody ChangePasswordRequestDto request) {
		profileService.changePassword(principal.getId(), request);
	}

	@DeleteMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal AppUserPrincipal principal,
			@Valid @RequestBody DeleteAccountRequestDto request, HttpServletResponse response) {
		profileService.deleteAccount(principal.getId(), request);
		cookieUtil.clearAuthCookie(response);
	}
}
