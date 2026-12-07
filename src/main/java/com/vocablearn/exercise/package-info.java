/**
 * Aşama 1 — Temel Soru ve Alıştırma Motoru.
 *
 * <ul>
 *   <li>{@code engine}: soru tipine göre Generator/Grader (çoktan seçmeli,
 *       boşluk doldurma, eşleştirme, yazma). Yeni tip = yeni sınıf + fabrikaya kayıt.</li>
 *   <li>{@code passage}, {@code conjunction}, {@code categoryquiz}, {@code question}:
 *       içerik türüne göre ince servis/controller katmanı.</li>
 *   <li>{@code event}: her puanlamadan sonra yayınlanan olay. Diğer modüller
 *       yalnızca bu olay üzerinden egzersizlerden haberdar olur.</li>
 * </ul>
 *
 * <p>Bağımlılık yönü: exercise → content, core. analysis/adaptive'e bağımlı değildir.
 */
package com.vocablearn.exercise;
