package com.vocablearn.analysis;

import com.vocablearn.core.learning.ContentChangedEvent;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Silinen bir kaynağın kavramlarına ait zayıflık / tekrar / karışıklık
 * satırlarını temizler, böylece panelde ve aralıklı tekrarda artık var
 * olmayan kelimeler görünmez. Cevap geçmişi (answer_log) korunur.
 * Silme ile aynı transaction içinde çalışır.
 */
@Component
@AnalysisModule
public class RemovedContentCleaner {

	@PersistenceContext
	private EntityManager entityManager;

	@EventListener
	public void onContentChanged(ContentChangedEvent event) {
		if (!event.removedConceptKeys().isEmpty()) {
			entityManager.createQuery("delete from UserConceptState s where s.conceptKey in :keys")
					.setParameter("keys", event.removedConceptKeys()).executeUpdate();
			entityManager.createQuery("delete from UserConfusion c where c.expectedKey in :keys or c.chosenKey in :keys")
					.setParameter("keys", event.removedConceptKeys()).executeUpdate();
		}
		if (!event.removedSkillKeys().isEmpty()) {
			entityManager.createQuery("delete from UserSkillState s where s.skillKey in :keys")
					.setParameter("keys", event.removedSkillKeys()).executeUpdate();
		}
	}
}
