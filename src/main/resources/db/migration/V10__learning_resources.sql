-- Kaynaklar modülü: kullanıcının yüklediği PDF kaynakları.
-- Yerleşik (seed) içerik bu tabloda tutulmaz; bir yükleme işlenince ürettiği
-- parça (passages) ve soru seti (quiz_sets) satırlarına buradan bağlanır.
CREATE TABLE learning_resources (
    id BIGSERIAL PRIMARY KEY,
    owner_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    title VARCHAR(255) NOT NULL,
    exam VARCHAR(20) NOT NULL,
    file_name VARCHAR(255),
    passage_id BIGINT REFERENCES passages(id) ON DELETE SET NULL,
    quiz_set_id BIGINT REFERENCES quiz_sets(id) ON DELETE SET NULL,
    word_count INT NOT NULL DEFAULT 0,
    sentence_count INT NOT NULL DEFAULT 0,
    question_count INT NOT NULL DEFAULT 0,
    notes TEXT,
    created_at TIMESTAMP NOT NULL
);
CREATE INDEX idx_learning_resources_exam ON learning_resources(exam);
