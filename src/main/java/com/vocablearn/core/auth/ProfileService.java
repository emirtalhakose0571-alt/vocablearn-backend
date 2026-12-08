package com.vocablearn.core.auth;

import com.vocablearn.core.exception.BadRequestException;
import com.vocablearn.core.exception.ResourceNotFoundException;
import com.vocablearn.core.security.JwtTokenProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kişisel bilgilerin görüntülenmesi ve değiştirilmesi. E-posta oturum
 * anahtarında taşındığı için e-posta değişince yeni token üretilir.
 */
@Service
@RequiredArgsConstructor
public class ProfileService {

	/** Güncellenmiş profil ve (e-posta değiştiyse) yeni oturum token'ı. */
	public record UpdateResult(ProfileDto profile, String newToken) {
	}

	private final AppUserRepository appUserRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtTokenProvider jwtTokenProvider;

	@Transactional(readOnly = true)
	public ProfileDto get(Long userId) {
		return toDto(load(userId));
	}

	@Transactional
	public UpdateResult update(Long userId, UpdateProfileRequestDto request) {
		AppUser user = load(userId);
		String email = request.email().trim();
		boolean emailChanged = !email.equalsIgnoreCase(user.getEmail());
		if (emailChanged) {
			requirePassword(user, request.currentPassword());
			if (appUserRepository.existsByEmail(email)) {
				throw new BadRequestException("Bu e-posta ile kayıtlı başka bir hesap var");
			}
			user.setEmail(email);
		}
		user.setDisplayName(request.displayName().trim());
		appUserRepository.save(user);
		return new UpdateResult(toDto(user), emailChanged ? jwtTokenProvider.generateToken(user) : null);
	}

	@Transactional
	public void changePassword(Long userId, ChangePasswordRequestDto request) {
		AppUser user = load(userId);
		requirePassword(user, request.currentPassword());
		user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
		appUserRepository.save(user);
	}

	/** Hesabı ve ona bağlı tüm çalışma verisini (veritabanında ON DELETE CASCADE) siler. */
	@Transactional
	public void deleteAccount(Long userId, DeleteAccountRequestDto request) {
		AppUser user = load(userId);
		requirePassword(user, request.currentPassword());
		appUserRepository.delete(user);
	}

	private void requirePassword(AppUser user, String password) {
		if (password == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
			throw new BadRequestException("Mevcut şifre yanlış");
		}
	}

	private AppUser load(Long userId) {
		return appUserRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("Kullanıcı bulunamadı"));
	}

	private static ProfileDto toDto(AppUser user) {
		return new ProfileDto(user.getId(), user.getEmail(), user.getDisplayName(), user.getRole().name(),
				user.getCreatedAt() == null ? null : user.getCreatedAt().toString());
	}
}
