-- Additive migration; run a verified backup before applying to an existing database.
CREATE TABLE IF NOT EXISTS personal_notebook (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    client_id VARCHAR(80) NOT NULL,
    type VARCHAR(20) NOT NULL,
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    time DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE KEY uk_notebook_user_client (user_id, client_id),
    KEY idx_notebook_user_time (user_id, time)
);
