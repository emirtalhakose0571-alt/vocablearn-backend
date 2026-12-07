-- Aşama 2: hata analizi ve zayıflık skorlaması.
-- answer_log: her cevabın değişmez kaydı; user_skill_state / user_concept_state:
-- zayıflık puanları (+ Aşama 3 için aralıklı tekrar alanları); user_confusion:
-- kullanıcının karıştırdığı kavram çiftleri. Ayrıntı: backend/README.md.

-- 1) Content tags for the past-exam quiz ---------------------------------
ALTER TABLE quiz_sets ADD COLUMN kind VARCHAR(30);
UPDATE quiz_sets SET kind = 'GRAMMAR'              WHERE order_index = 1;
UPDATE quiz_sets SET kind = 'SENTENCE_COMPLETION'  WHERE order_index = 2;
UPDATE quiz_sets SET kind = 'TRANSLATION'          WHERE order_index = 3;
UPDATE quiz_sets SET kind = 'IRRELEVANT_SENTENCE'  WHERE order_index = 4;
UPDATE quiz_sets SET kind = 'PARAGRAPH_COMPLETION' WHERE order_index = 5;
UPDATE quiz_sets SET kind = 'RESTATEMENT'          WHERE order_index = 6;

-- Comma-separated skill keys of the correct option, filled by the seeder / startup backfill.
ALTER TABLE quiz_questions ADD COLUMN skill_keys VARCHAR(255);

-- 2) Append-only answer log ----------------------------------------------
CREATE TABLE answer_log (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    answered_at TIMESTAMP NOT NULL,
    source VARCHAR(40) NOT NULL,
    exercise_type VARCHAR(30),
    item_ref VARCHAR(80) NOT NULL,
    skill_keys VARCHAR(255) NOT NULL,
    concept_key VARCHAR(80),
    correct BOOLEAN NOT NULL,
    chosen_concept_key VARCHAR(80),
    answer_text VARCHAR(255)
);
CREATE INDEX idx_answer_log_user_time ON answer_log(user_id, answered_at);
CREATE INDEX idx_answer_log_user_item ON answer_log(user_id, item_ref);

-- 3) Per-user, per-skill weakness ----------------------------------------
CREATE TABLE user_skill_state (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    skill_key VARCHAR(80) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    correct_count INT NOT NULL DEFAULT 0,
    incorrect_count INT NOT NULL DEFAULT 0,
    w_total DOUBLE PRECISION NOT NULL DEFAULT 0,
    w_wrong DOUBLE PRECISION NOT NULL DEFAULT 0,
    weakness_score DOUBLE PRECISION NOT NULL DEFAULT 0.3,
    decayed_at TIMESTAMP NOT NULL,
    last_seen_at TIMESTAMP,
    last_wrong_at TIMESTAMP,
    UNIQUE (user_id, skill_key)
);

-- 4) Per-user, per-concept state (replaces word_mastery / conjunction_mastery; carries SRS fields)
CREATE TABLE user_concept_state (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    concept_key VARCHAR(80) NOT NULL,
    kind VARCHAR(20) NOT NULL,
    skill_key VARCHAR(80) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    correct_count INT NOT NULL DEFAULT 0,
    incorrect_count INT NOT NULL DEFAULT 0,
    w_total DOUBLE PRECISION NOT NULL DEFAULT 0,
    w_wrong DOUBLE PRECISION NOT NULL DEFAULT 0,
    weakness_score DOUBLE PRECISION NOT NULL DEFAULT 0.3,
    decayed_at TIMESTAMP NOT NULL,
    last_seen_at TIMESTAMP,
    last_wrong_at TIMESTAMP,
    ease DOUBLE PRECISION NOT NULL DEFAULT 2.5,
    interval_days DOUBLE PRECISION NOT NULL DEFAULT 0,
    reps INT NOT NULL DEFAULT 0,
    lapses INT NOT NULL DEFAULT 0,
    due_at TIMESTAMP,
    UNIQUE (user_id, concept_key)
);
CREATE INDEX idx_user_concept_state_due ON user_concept_state(user_id, due_at);
CREATE INDEX idx_user_concept_state_skill ON user_concept_state(user_id, skill_key);

-- 5) Directed confusion pairs: expected X, user chose Y -------------------
CREATE TABLE user_confusion (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    expected_key VARCHAR(80) NOT NULL,
    chosen_key VARCHAR(80) NOT NULL,
    kind VARCHAR(20) NOT NULL,
    hit_count INT NOT NULL DEFAULT 0,
    weight DOUBLE PRECISION NOT NULL DEFAULT 0,
    decayed_at TIMESTAMP NOT NULL,
    last_at TIMESTAMP NOT NULL,
    UNIQUE (user_id, expected_key, chosen_key)
);
CREATE INDEX idx_user_confusion_chosen ON user_confusion(user_id, chosen_key);

-- 6) Carry over existing mastery counters ---------------------------------
INSERT INTO user_concept_state
    (user_id, concept_key, kind, skill_key, attempts, correct_count, incorrect_count,
     w_total, w_wrong, weakness_score, decayed_at, last_seen_at, due_at)
SELECT m.user_id,
       'vocab:' || CAST(m.vocabulary_word_id AS VARCHAR),
       'vocab',
       'vocab.passage.' || CAST(w.passage_id AS VARCHAR),
       m.correct_count + m.incorrect_count, m.correct_count, m.incorrect_count,
       LEAST(m.correct_count + m.incorrect_count, 10),
       LEAST(m.correct_count + m.incorrect_count, 10) * CAST(m.incorrect_count AS DOUBLE PRECISION)
           / (m.correct_count + m.incorrect_count),
       (LEAST(m.correct_count + m.incorrect_count, 10) * CAST(m.incorrect_count AS DOUBLE PRECISION)
           / (m.correct_count + m.incorrect_count) + 1.2)
           / (LEAST(m.correct_count + m.incorrect_count, 10) + 4.0),
       COALESCE(m.last_practiced_at, CURRENT_TIMESTAMP),
       m.last_practiced_at,
       COALESCE(m.last_practiced_at, CURRENT_TIMESTAMP)
FROM word_mastery m
JOIN vocabulary_words w ON w.id = m.vocabulary_word_id
WHERE m.correct_count + m.incorrect_count > 0;

INSERT INTO user_concept_state
    (user_id, concept_key, kind, skill_key, attempts, correct_count, incorrect_count,
     w_total, w_wrong, weakness_score, decayed_at, last_seen_at, due_at)
SELECT m.user_id,
       'conj:' || CAST(m.conjunction_entry_id AS VARCHAR),
       'conj',
       'conj.cat.' || CAST(e.category_id AS VARCHAR),
       m.correct_count + m.incorrect_count, m.correct_count, m.incorrect_count,
       LEAST(m.correct_count + m.incorrect_count, 10),
       LEAST(m.correct_count + m.incorrect_count, 10) * CAST(m.incorrect_count AS DOUBLE PRECISION)
           / (m.correct_count + m.incorrect_count),
       (LEAST(m.correct_count + m.incorrect_count, 10) * CAST(m.incorrect_count AS DOUBLE PRECISION)
           / (m.correct_count + m.incorrect_count) + 1.2)
           / (LEAST(m.correct_count + m.incorrect_count, 10) + 4.0),
       COALESCE(m.last_practiced_at, CURRENT_TIMESTAMP),
       m.last_practiced_at,
       COALESCE(m.last_practiced_at, CURRENT_TIMESTAMP)
FROM conjunction_mastery m
JOIN conjunction_entries e ON e.id = m.conjunction_entry_id
WHERE m.correct_count + m.incorrect_count > 0;

-- word_mastery / conjunction_mastery are intentionally NOT dropped here: nothing writes
-- to them after this release; drop them in V9 once the new tables are verified.
