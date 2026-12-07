package com.vocablearn.exercise.session;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * A set of questions the server issued to one user, with the answer key kept
 * server-side ({@link SessionPayload} as JSON). Grading reads the key from
 * here, never from the client, so a client can neither see nor forge what
 * was asked. Used by the adaptive study sessions and the category quizzes.
 */
@Entity
@Table(name = "exercise_session")
@Getter
@Setter
public class ExerciseSession {

	@Id
	private UUID id;

	@Column(nullable = false)
	private Long userId;

	@Column(nullable = false, length = 40)
	private String purpose;

	@Column(nullable = false)
	private long seed;

	@Column(nullable = false, columnDefinition = "TEXT")
	private String payload;

	@Column(nullable = false)
	private int itemCount;

	@Column(nullable = false)
	private int unitCount;

	@Column(nullable = false)
	private int reviewCount;

	@Column(nullable = false)
	private int answeredCount;

	@Column(nullable = false)
	private int correctCount;

	@Column(nullable = false)
	private Instant createdAt;

	@Column(nullable = false)
	private Instant expiresAt;

	private Instant completedAt;

	@Version
	private long version;
}
