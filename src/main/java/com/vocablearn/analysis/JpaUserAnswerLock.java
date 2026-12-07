package com.vocablearn.analysis;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;

/** Row lock on the user's own {@code users} row ({@code SELECT ... FOR UPDATE}), released at commit. */
@Component
@AnalysisModule
public class JpaUserAnswerLock implements UserAnswerLock {

	@PersistenceContext
	private EntityManager entityManager;

	@Override
	public void lock(Long userId) {
		entityManager.createNativeQuery("SELECT id FROM users WHERE id = :id FOR UPDATE")
				.setParameter("id", userId)
				.getResultList();
	}
}
