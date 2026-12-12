-- Entry pages filter and sort by goal + date, and the chart asks for the
-- earliest entry date; the single-column goal index cannot serve the sort.
CREATE INDEX idx_daily_entries_goal_id_entry_date
    ON daily_entries (goal_id, entry_date);
