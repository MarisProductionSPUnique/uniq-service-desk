CREATE SCHEMA IF NOT EXISTS uniq_itsm;
CREATE SEQUENCE IF NOT EXISTS uniq_itsm.incident_number START WITH 1001;
CREATE TABLE IF NOT EXISTS uniq_itsm.incident (
    number bigint PRIMARY KEY,
    autosys_request_id text UNIQUE,
    payload jsonb NOT NULL CHECK (jsonb_typeof(payload) = 'object')
);
ALTER TABLE uniq_itsm.incident ENABLE ROW LEVEL SECURITY;
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'uniq_itsm_runtime') THEN
        CREATE ROLE uniq_itsm_runtime NOLOGIN;
    END IF;
END
$$;
REVOKE ALL ON SCHEMA uniq_itsm FROM PUBLIC, anon, authenticated;
REVOKE ALL ON ALL TABLES IN SCHEMA uniq_itsm FROM PUBLIC, anon, authenticated;
GRANT USAGE ON SCHEMA uniq_itsm TO uniq_itsm_runtime;
GRANT SELECT, INSERT, UPDATE ON uniq_itsm.incident TO uniq_itsm_runtime;
GRANT USAGE ON SEQUENCE uniq_itsm.incident_number TO uniq_itsm_runtime;
CREATE POLICY incident_runtime ON uniq_itsm.incident TO uniq_itsm_runtime USING (true) WITH CHECK (true);
