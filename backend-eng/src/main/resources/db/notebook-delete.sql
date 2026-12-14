-- Back up first; run once only if the column is absent.
-- Hibernate ddl-auto=update adds the same column automatically on existing installations.
ALTER TABLE personal_notebook ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT FALSE;
