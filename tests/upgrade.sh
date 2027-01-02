#!/usr/bin/env bash
# Only run in the disposable PostgreSQL service provided by Application checks.
set -euo pipefail
export PGHOST=127.0.0.1 PGUSER=postgres PGPASSWORD="$ENERGY_TEST_PG_PASSWORD"
migrations=backend/user-session/src/main/resources/db/migration
diff -r "$migrations" backend/energy-integrator/src/main/resources/db/migration
createdb prior
createdb restored
for file in "$migrations"/V{1,2,3}__*.sql; do
  psql -Xq -v ON_ERROR_STOP=1 -d prior -f "$file"
done
psql -Xq -v ON_ERROR_STOP=1 -d prior <<'SQL'
INSERT INTO users(username,email,password) VALUES ('test','test@example.invalid','disabled');
INSERT INTO audit_log(event_type) VALUES ('fixture');
SQL
# Match the server's major version even when the runner has a newer pg_dump.
client() {
  docker run --rm -i --network host -e PGHOST -e PGUSER -e PGPASSWORD postgres:15-alpine "$@"
}
client pg_dump -Fc prior | client pg_restore --exit-on-error -d restored
for file in "$migrations"/V{4,5}__*.sql; do
  psql -Xq -v ON_ERROR_STOP=1 -d restored -f "$file"
done
psql -Xq -v ON_ERROR_STOP=1 -d restored <<'SQL'
DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM users WHERE username='test' AND NOT consent_data_processing
        AND NOT consent_marketing AND NOT consent_analytics AND privacy_policy_accepted_at IS NULL)
    OR NOT EXISTS (SELECT FROM audit_log WHERE event_type='fixture')
    OR to_regclass('idx_user_sessions_retention') IS NULL
  THEN RAISE EXCEPTION 'Upgrade did not preserve the expected history'; END IF;
  INSERT INTO consent_log(user_id,consent_type,granted) SELECT id,'analytics',false FROM users;
  DELETE FROM users WHERE username='test';
  IF EXISTS (SELECT FROM consent_log) THEN RAISE EXCEPTION 'Orphan consent history'; END IF;
END $$;
SQL
