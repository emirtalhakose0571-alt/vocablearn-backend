-- Aşama 3: sunucu tarafında saklanan soru oturumları (cevap anahtarı istemciye gitmez)
-- ve V8'de taşınan eski tekrar yığınının günlere yayılması.
CREATE TABLE exercise_session (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    purpose VARCHAR(40) NOT NULL,
    seed BIGINT NOT NULL,
    payload TEXT NOT NULL,
    item_count INT NOT NULL,
    unit_count INT NOT NULL,
    review_count INT NOT NULL DEFAULT 0,
    answered_count INT NOT NULL DEFAULT 0,
    correct_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    completed_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_exercise_session_user ON exercise_session(user_id, purpose, created_at);

-- V8 carried old mastery rows over with due_at = last_practiced_at, so they are all overdue at once.
-- Legacy rows are exactly: answered, never scheduled since (reps = 0, lapses = 0, interval_days = 0).
-- Spread them 20 per user per day, weakest first, starting now.
UPDATE user_concept_state s
SET due_at = CURRENT_TIMESTAMP + (r.slot * INTERVAL '1 day')
FROM (SELECT id,
             (ROW_NUMBER() OVER (PARTITION BY user_id
                                 ORDER BY weakness_score DESC, last_seen_at ASC NULLS FIRST, id) - 1) / 20 AS slot
      FROM user_concept_state
      WHERE attempts > 0 AND reps = 0 AND lapses = 0 AND interval_days = 0) r
WHERE s.id = r.id;
