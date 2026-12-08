/**
 * Kaynaklar modülü: yerleşik içeriğin (seed JSON) sınav sekmelerine göre
 * listelenmesi ve kullanıcının PDF yükleyip silebilmesi. PDF'ler tamamen
 * kural tabanlı işlenir (PDFBox ile metin çıkarma + {@link
 * com.vocablearn.resources.ResourceTextParser}); harici AI kullanılmaz.
 * Üretilen içerik mevcut tablolara (passages / vocabulary_words /
 * quiz_sets) yazılır, böylece alıştırmalar, hata analizi ve aralıklı tekrar
 * ek kod olmadan onu kullanır. Bağımlılıklar: core + content.
 * {@code app.modules.resources.enabled=false} ile tamamen kapanır.
 */
package com.vocablearn.resources;
