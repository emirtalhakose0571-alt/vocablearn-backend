package com.vocablearn.core.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Ad ve e-posta güncelleme. E-posta değişiyorsa mevcut şifre zorunludur. */
public record UpdateProfileRequestDto(
		@NotBlank @Size(min = 2, max = 100) String displayName,
		@NotBlank @Email String email,
		String currentPassword) {
}
