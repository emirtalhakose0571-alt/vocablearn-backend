package com.vocablearn.core.learning;

import java.util.Set;

/**
 * Öğrenilebilir içerik çalışma anında değişti (ör. bir PDF kaynağı eklendi
 * veya silindi). Modüller birbirine bağımlı olmadan buna tepki verir:
 * adaptive içerik dizinini yeniler, analysis silinen kavramların durumunu
 * temizler. Hiçbir dinleyici yoksa olay sessizce düşer.
 *
 * @param removedConceptKeys silinen kavram anahtarları (ör. {@code vocab:42}); ekleme için boş
 * @param removedSkillKeys silinen, yalnızca o içeriğe ait beceri anahtarları; ekleme için boş
 */
public record ContentChangedEvent(Set<String> removedConceptKeys, Set<String> removedSkillKeys) {

	public static ContentChangedEvent added() {
		return new ContentChangedEvent(Set.of(), Set.of());
	}
}
