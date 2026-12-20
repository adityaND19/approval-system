-- V3: Add optimistic locking version column to requests table
-- Prevents concurrent approve/reject race conditions from writing duplicate audit entries.

ALTER TABLE requests
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
