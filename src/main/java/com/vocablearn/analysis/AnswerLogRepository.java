package com.vocablearn.analysis;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AnswerLogRepository extends JpaRepository<AnswerLog, Long> {

	@Query("select distinct a.itemRef from AnswerLog a where a.userId = :userId and a.answeredAt >= :since")
	List<String> findItemRefsSince(@Param("userId") Long userId, @Param("since") Instant since);

	long countByUserId(Long userId);
}
