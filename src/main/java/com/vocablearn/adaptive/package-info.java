/**
 * Aşama 3 — Algoritmik Soru Seçimi ve Dinamik Türetme (henüz boş).
 *
 * <p>Buraya gelecekler:
 * <ul>
 *   <li>Ağırlıklı soru seçimi ve aralıklı tekrar (spaced repetition) zamanlayıcısı</li>
 *   <li>Kural tabanlı şablon motoru: takılınan kelime/kurala göre yeni
 *       boşluk doldurma ve eşleştirme soruları</li>
 *   <li>Çeldirici seçici: kullanıcının daha önce yanlış işaretlediği kavramlar</li>
 * </ul>
 *
 * <p>Kurallar: dışarıdan hazır yapay zekâ API'si kullanılmaz. Bean'ler
 * {@code app.modules.adaptive.enabled} ayarına bağlanır. Veri okumak için
 * analysis ve content modüllerini kullanır; egzersiz motoruna yeni soru
 * tipi eklerken {@code exercise.engine} içindeki Generator/Grader
 * fabrikalarına yeni bir sınıf eklemek yeterlidir.
 */
package com.vocablearn.adaptive;
