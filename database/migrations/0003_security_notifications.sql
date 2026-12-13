-- Persistent per-device security notices and account-wide deletion cooldown state.
CREATE TABLE IF NOT EXISTS security_notifications (
    id TEXT PRIMARY KEY,
    user_id TEXT NOT NULL,
    recipient_device_id TEXT NOT NULL,
    event_type TEXT NOT NULL,
    device_id TEXT NOT NULL,
    device_name TEXT NOT NULL,
    description TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    is_read INTEGER NOT NULL DEFAULT 0,
    high_priority INTEGER NOT NULL DEFAULT 0,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_security_notifications_recipient
    ON security_notifications(user_id, recipient_device_id, created_at);

CREATE TABLE IF NOT EXISTS account_security_state (
    user_id TEXT PRIMARY KEY,
    bulk_delete_cooldown_until INTEGER NOT NULL DEFAULT 0,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

INSERT OR IGNORE INTO account_security_state (user_id, bulk_delete_cooldown_until)
SELECT id, 0 FROM users;

CREATE TABLE IF NOT EXISTS vault_delete_transitions (
    id TEXT PRIMARY KEY,
    user_id TEXT NOT NULL,
    record_id TEXT NOT NULL,
    record_version INTEGER NOT NULL,
    device_id TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    UNIQUE (user_id, record_id, record_version),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_vault_delete_transitions_window
    ON vault_delete_transitions(user_id, created_at);

CREATE TABLE IF NOT EXISTS security_incidents (
    id TEXT PRIMARY KEY,
    user_id TEXT NOT NULL,
    event_type TEXT NOT NULL,
    description TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    cooldown_until INTEGER NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
