package com.vocablearn.exercise.session;

import com.vocablearn.core.exception.BadRequestException;
import com.vocablearn.core.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Creates, loads (with ownership / expiry checks) and saves server-issued sessions. */
@Service
@RequiredArgsConstructor
@Transactional
public class ExerciseSessionService {

	private final ExerciseSessionRepository repository;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	public ExerciseSession create(Long userId, String purpose, long seed, SessionPayload payload, Duration ttl,
			int unitCount, int reviewCount) {
		Instant now = clock.instant();
		repository.deleteExpired(userId, now.minus(Duration.ofDays(1)));
		ExerciseSession session = new ExerciseSession();
		session.setId(UUID.randomUUID());
		session.setUserId(userId);
		session.setPurpose(purpose);
		session.setSeed(seed);
		session.setItemCount(payload.getItems().size());
		session.setUnitCount(unitCount);
		session.setReviewCount(reviewCount);
		session.setCreatedAt(now);
		session.setExpiresAt(now.plus(ttl));
		write(session, payload);
		return repository.save(session);
	}

	/** The caller's own, unexpired session of this purpose; 404 otherwise (400 when expired). */
	public ExerciseSession loadOpen(Long userId, String sessionId, String purpose) {
		UUID id = parse(sessionId);
		ExerciseSession session = id == null ? null : repository.findById(id).orElse(null);
		if (session == null || !session.getUserId().equals(userId) || !session.getPurpose().equals(purpose)) {
			throw new ResourceNotFoundException("Oturum bulunamadı");
		}
		if (session.getExpiresAt().isBefore(clock.instant())) {
			throw new BadRequestException("Oturumun süresi doldu");
		}
		return session;
	}

	/** Like {@link #loadOpen} but also returns expired sessions (for read-only resume). */
	public ExerciseSession loadOwned(Long userId, String sessionId, String purpose) {
		UUID id = parse(sessionId);
		ExerciseSession session = id == null ? null : repository.findById(id).orElse(null);
		if (session == null || !session.getUserId().equals(userId) || !session.getPurpose().equals(purpose)) {
			throw new ResourceNotFoundException("Oturum bulunamadı");
		}
		return session;
	}

	public SessionPayload read(ExerciseSession session) {
		try {
			return objectMapper.readValue(session.getPayload(), SessionPayload.class);
		} catch (JacksonException e) {
			throw new IllegalStateException("Corrupt session payload " + session.getId(), e);
		}
	}

	public void write(ExerciseSession session, SessionPayload payload) {
		session.setPayload(objectMapper.writeValueAsString(payload));
	}

	public ExerciseSession save(ExerciseSession session) {
		return repository.save(session);
	}

	/** Review units already served today (sum over this purpose's sessions created since {@code startOfDay}). */
	@Transactional(readOnly = true)
	public int reviewedToday(Long userId, String purpose, Instant startOfDay) {
		return (int) repository.sumReviewCount(userId, purpose, startOfDay);
	}

	public Instant now() {
		return clock.instant();
	}

	private static UUID parse(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		try {
			return UUID.fromString(value.trim());
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}
