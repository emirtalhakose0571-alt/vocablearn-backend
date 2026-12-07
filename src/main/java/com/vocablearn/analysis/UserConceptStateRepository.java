package com.vocablearn.analysis;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserConceptStateRepository extends JpaRepository<UserConceptState, Long> {

	Optional<UserConceptState> findByUserIdAndConceptKey(Long userId, String conceptKey);

	List<UserConceptState> findByUserId(Long userId);

	List<UserConceptState> findByUserIdAndKind(Long userId, String kind);

	/** Due rows the user has actually answered (collateral-only rows are not reviews yet). */
	List<UserConceptState> findByUserIdAndAttemptsGreaterThanAndDueAtLessThanEqualOrderByDueAtAsc(
			Long userId, int minAttemptsExclusive, Instant now, Pageable page);
}
