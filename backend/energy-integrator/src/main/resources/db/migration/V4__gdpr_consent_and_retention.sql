-- GDPR Article 7: Consent tracking columns
ALTER TABLE users ADD COLUMN IF NOT EXISTS consent_data_processing BOOLEAN DEFAULT false;
ALTER TABLE users ADD COLUMN IF NOT EXISTS consent_data_processing_at TIMESTAMP;
ALTER TABLE users ADD COLUMN IF NOT EXISTS consent_marketing BOOLEAN DEFAULT false;
ALTER TABLE users ADD COLUMN IF NOT EXISTS consent_marketing_at TIMESTAMP;
ALTER TABLE users ADD COLUMN IF NOT EXISTS consent_analytics BOOLEAN DEFAULT false;
ALTER TABLE users ADD COLUMN IF NOT EXISTS consent_analytics_at TIMESTAMP;
ALTER TABLE users ADD COLUMN IF NOT EXISTS privacy_policy_accepted_at TIMESTAMP;
ALTER TABLE users ADD COLUMN IF NOT EXISTS data_deletion_requested_at TIMESTAMP;

-- GDPR Article 30: Record of processing activities — consent history
CREATE TABLE IF NOT EXISTS consent_log (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    consent_type VARCHAR(50) NOT NULL,
    granted BOOLEAN NOT NULL,
    ip_address VARCHAR(100),
    user_agent TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_consent_log_user_id ON consent_log(user_id);
CREATE INDEX IF NOT EXISTS idx_consent_log_type ON consent_log(consent_type);

-- V3 indexes audit_log(created_at). Apply moving cutoffs in the cleanup
-- queries because PostgreSQL requires immutable index predicates.
CREATE INDEX IF NOT EXISTS idx_user_sessions_retention ON user_sessions(expires_at);
CREATE INDEX IF NOT EXISTS idx_users_deletion ON users(data_deletion_requested_at)
    WHERE data_deletion_requested_at IS NOT NULL;
