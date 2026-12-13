-- Entries logged during a target pause (validTo gap) have no effective
-- target; their snapshot is null instead of a fabricated value.
ALTER TABLE daily_entries ALTER COLUMN target_value DROP NOT NULL;
