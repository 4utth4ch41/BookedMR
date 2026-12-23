-- ASCII case folding is independent of the database's default locale.
ALTER TABLE users ADD COLUMN username VARCHAR(30) COLLATE "C";

-- Prefer the recorded first Admin, then the oldest Admin on an unseeded installation.
-- The two namespaces are disjoint and the full bigint primary key fits without truncation.
WITH first_admin AS (
    SELECT u.id
    FROM users u
    WHERE u.role = 'ADMIN'
    ORDER BY EXISTS (
        SELECT 1 FROM audit_logs a
        WHERE a.module = 'M01' AND a.event_type = 'FIRST_ADMIN_SEEDED'
          AND a.entity_type = 'USER' AND a.entity_id = u.id::text AND a.outcome = 'SUCCESS'
    ) DESC, u.id
    LIMIT 1
)
UPDATE users
SET username = CASE WHEN id = (SELECT id FROM first_admin) THEN 'admin'
                    ELSE 'user-' || id::text END;

ALTER TABLE users
    ALTER COLUMN username SET NOT NULL,
    ADD CONSTRAINT ck_users_username CHECK (username ~ '^[A-Za-z0-9._-]{3,30}$');

-- A collision aborts the transactional migration rather than renaming an account.
CREATE UNIQUE INDEX uq_users_username ON users (LOWER(username));
