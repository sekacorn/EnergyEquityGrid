-- One short-lived challenge per account, shared by all session workers.
CREATE TABLE mfa_challenges (
    user_id BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    challenge_digest VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    attempts_left SMALLINT NOT NULL CHECK (attempts_left BETWEEN 1 AND 5)
);
CREATE INDEX idx_mfa_challenges_expiry ON mfa_challenges(expires_at);
