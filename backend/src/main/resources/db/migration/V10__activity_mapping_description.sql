-- Free-text note on a mapping, e.g. how the coefficient was derived
-- ("walking ~65 kcal/km, 1 km ~1300 steps, so ~20 steps/kcal").
-- Nullable: existing mappings simply have no description yet.

ALTER TABLE activity_mappings
    ADD COLUMN description VARCHAR(1000);
