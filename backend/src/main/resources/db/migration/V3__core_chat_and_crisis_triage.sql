-- =============================================================================
-- MindHaven Increment 3 Database Schema (PostgreSQL / Supabase)
-- Core System Features: Topic Chatrooms, Crisis Triage Incidents,
-- Private Counselor Interventions, On-Call SMS Escalation Logs,
-- Peer Support Reactions, and Student Mood Check-Ins.
-- =============================================================================

CREATE TABLE IF NOT EXISTS mindhaven.chat_message (
    message_id          UUID PRIMARY KEY,
    room_id             UUID NOT NULL REFERENCES mindhaven.topic_room(room_id) ON DELETE CASCADE,
    sender_id           UUID NOT NULL,
    sender_role         VARCHAR(32) NOT NULL,
    sender_display_name VARCHAR(120) NOT NULL,
    sender_avatar_code  VARCHAR(40),
    content             TEXT NOT NULL,
    risk_level          VARCHAR(24) NOT NULL DEFAULT 'LOW_GREEN',
    risk_score          INT NOT NULL DEFAULT 0,
    flagged             BOOLEAN NOT NULL DEFAULT FALSE,
    removed             BOOLEAN NOT NULL DEFAULT FALSE,
    removed_reason      VARCHAR(255),
    support_count       INT NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_chat_message_room_created
    ON mindhaven.chat_message(room_id, created_at DESC);

CREATE TABLE IF NOT EXISTS mindhaven.message_support (
    support_id  UUID PRIMARY KEY,
    message_id  UUID NOT NULL REFERENCES mindhaven.chat_message(message_id) ON DELETE CASCADE,
    user_id     UUID NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_message_support_user UNIQUE (message_id, user_id)
);

CREATE TABLE IF NOT EXISTS mindhaven.crisis_incident (
    incident_id             UUID PRIMARY KEY,
    room_id                 UUID NOT NULL REFERENCES mindhaven.topic_room(room_id) ON DELETE CASCADE,
    room_name               VARCHAR(100) NOT NULL,
    message_id              UUID NOT NULL UNIQUE REFERENCES mindhaven.chat_message(message_id) ON DELETE CASCADE,
    student_pseudonym_id    UUID NOT NULL REFERENCES mindhaven.student_profile(pseudonym_id) ON DELETE CASCADE,
    student_handle          VARCHAR(60) NOT NULL,
    message_excerpt         TEXT NOT NULL,
    severity                VARCHAR(24) NOT NULL,
    risk_score              INT NOT NULL,
    triage_source           VARCHAR(32) NOT NULL,
    ai_rationale            TEXT NOT NULL,
    status                  VARCHAR(24) NOT NULL DEFAULT 'OPEN',
    assigned_counselor_id   UUID REFERENCES mindhaven.staff_user(staff_id) ON DELETE SET NULL,
    assigned_counselor_name VARCHAR(120),
    resolution_notes        TEXT,
    sms_dispatched          BOOLEAN NOT NULL DEFAULT FALSE,
    sms_recipient_count     INT NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    acknowledged_at         TIMESTAMPTZ,
    resolved_at             TIMESTAMPTZ,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_crisis_incident_status_created
    ON mindhaven.crisis_incident(status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_crisis_incident_student
    ON mindhaven.crisis_incident(student_pseudonym_id, created_at DESC);

CREATE TABLE IF NOT EXISTS mindhaven.intervention_message (
    intervention_id     UUID PRIMARY KEY,
    incident_id         UUID NOT NULL REFERENCES mindhaven.crisis_incident(incident_id) ON DELETE CASCADE,
    sender_id           UUID NOT NULL,
    sender_role         VARCHAR(32) NOT NULL,
    sender_display_name VARCHAR(120) NOT NULL,
    content             TEXT NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_intervention_message_incident
    ON mindhaven.intervention_message(incident_id, created_at ASC);

CREATE TABLE IF NOT EXISTS mindhaven.sms_alert_log (
    alert_id           UUID PRIMARY KEY,
    incident_id        UUID NOT NULL REFERENCES mindhaven.crisis_incident(incident_id) ON DELETE CASCADE,
    counselor_id       UUID REFERENCES mindhaven.staff_user(staff_id) ON DELETE SET NULL,
    counselor_name     VARCHAR(120) NOT NULL,
    recipient_mobile   VARCHAR(32) NOT NULL,
    message_body       TEXT NOT NULL,
    delivery_status    VARCHAR(32) NOT NULL,
    provider_reference VARCHAR(120),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_sms_alert_log_incident
    ON mindhaven.sms_alert_log(incident_id, created_at DESC);

CREATE TABLE IF NOT EXISTS mindhaven.mood_checkin (
    checkin_id           UUID PRIMARY KEY,
    student_pseudonym_id UUID NOT NULL REFERENCES mindhaven.student_profile(pseudonym_id) ON DELETE CASCADE,
    mood_code            VARCHAR(32) NOT NULL,
    intensity            INT NOT NULL DEFAULT 3,
    note                 VARCHAR(240),
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_mood_checkin_student
    ON mindhaven.mood_checkin(student_pseudonym_id, created_at DESC);
