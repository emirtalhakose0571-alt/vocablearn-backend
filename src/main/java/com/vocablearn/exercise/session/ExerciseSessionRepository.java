package com.vocablearn.exercise.session;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExerciseSessionRepository extends JpaRepository<ExerciseSession, UUID> {

	@Modifying
	@Query("delete from ExerciseSession s where s.userId = :userId and s.expiresAt < :before")
	int deleteExpired(@Param("userId") Long userId, @Param("before") Instant before);

	@Query("select coalesce(sum(s.reviewCount), 0) from ExerciseSession s "
			+ "where s.userId = :userId and s.purpose = :purpose and s.createdAt >= :since")
	long sumReviewCount(@Param("userId") Long userId, @Param("purpose") String purpose, @Param("since") Instant since);
}
