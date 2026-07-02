-- Demo data so the API can be exercised end-to-end right after `docker-compose up`.
-- Passwords (bcrypt hashed below): admin/Admin#2026, fintech1/Fintech#2026, auditor1/Auditor#2026

INSERT INTO fintechs (id, name, status)
VALUES ('11111111-1111-1111-1111-111111111111', 'Demo Fintech S.A.', 'ACTIVE');

INSERT INTO app_users (username, password_hash, role, fintech_id) VALUES
    ('admin',    '$2b$10$0azmzpxYJ3rocmLt7PnZc.AL76PuZ.SxBYaWlfD30VDrUL5RP/KHu', 'ADMIN', NULL),
    ('fintech1', '$2b$10$Nath.0C.Y1kFzpr7HLXrreGDcaWq25Kh7/4HT65dvwRopcJNX0Wse', 'FINTECH', '11111111-1111-1111-1111-111111111111'),
    ('auditor1', '$2b$10$kKV.h/w9frlJvRqUOVpAwOLZsHJhiJbMe1uxaZFC3YAy42eyJDxUW', 'AUDITOR', NULL);
