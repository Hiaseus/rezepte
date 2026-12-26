ALTER TABLE plan_entries ADD COLUMN person_count integer NOT NULL DEFAULT 3;
ALTER TABLE plan_entries ADD CONSTRAINT plan_entries_person_count_positive CHECK (person_count > 0);
ALTER TABLE plan_entries ALTER COLUMN person_count DROP DEFAULT;
ALTER TABLE recipes ALTER COLUMN vegetarian SET DEFAULT true;
