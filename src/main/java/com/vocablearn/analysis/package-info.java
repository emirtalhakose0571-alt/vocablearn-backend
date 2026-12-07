/**
 * Aşama 2 — Hata Analizi ve Zayıflık Skorlama.
 *
 * <p>Egzersiz modülünden gelen {@link com.vocablearn.exercise.event.ExerciseAnsweredEvent}
 * olaylarını dinler ({@link com.vocablearn.analysis.AnswerAnalyzer}): her
 * cevabı kaydeder, beceri (alt kategori) ve kavram bazında zamanla sönümlenen
 * zayıflık puanlarını, karıştırılan kavram çiftlerini ve aralıklı tekrar
 * alanlarını günceller. Okuma tarafı: panel için {@code /api/analysis/*},
 * Aşama 3 için {@link com.vocablearn.analysis.WeaknessQueryService}.
 *
 * <p>Bağımlılık yönü: analysis → content, exercise.event. Egzersiz modülü bu
 * pakete hiç bağımlı değildir.
 */
package com.vocablearn.analysis;
