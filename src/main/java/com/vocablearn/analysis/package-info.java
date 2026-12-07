/**
 * Aşama 2 — Hata Analizi ve Zayıflık Skorlama.
 *
 * <p>Egzersiz modülünden gelen {@link com.vocablearn.exercise.event.ExerciseAnsweredEvent}
 * olaylarını dinler. Şu an kelime/bağlaç bazında doğru-yanlış sayaçlarını
 * tutar ({@link com.vocablearn.analysis.MasteryUpdater}) ve ilerleme panelini
 * besler. Alt kategori hataları, karıştırılan kavramlar ve konu ağırlık
 * puanları buraya eklenecek.
 *
 * <p>Bağımlılık yönü: analysis → content, exercise.event. Egzersiz modülü bu
 * pakete hiç bağımlı değildir.
 */
package com.vocablearn.analysis;
