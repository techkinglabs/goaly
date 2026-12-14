-- Goal priority: verbal HIGH / MEDIUM / LOW, not a numeric scale.
-- Existing goals become MEDIUM via the column default; the default
-- stays so a raw insert that omits priority also lands on MEDIUM
-- instead of failing. The check constraint is the database guard
-- behind the GoalPriority enum.

ALTER TABLE goals
    ADD COLUMN priority VARCHAR(255) NOT NULL DEFAULT 'MEDIUM';

ALTER TABLE goals
    ADD CONSTRAINT goals_priority_check
        CHECK (priority IN ('HIGH', 'MEDIUM', 'LOW'));
