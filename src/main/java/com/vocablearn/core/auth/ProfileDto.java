package com.vocablearn.core.auth;

/** Kullanıcının kendi kişisel bilgileri (şifre özeti asla dönmez). */
public record ProfileDto(Long id, String email, String displayName, String role, String createdAt) {
}
