CREATE TABLE recipes (
    id varchar(64) PRIMARY KEY,
    version bigint NOT NULL DEFAULT 0,
    name varchar(255) NOT NULL CHECK (length(btrim(name)) > 0),
    portions varchar(40) NOT NULL CHECK (portions ~ '^[0-9]{1,12}(\.[0-9]{1,12})?$' AND portions::numeric > 0),
    vegetarian boolean NOT NULL,
    instructions text NOT NULL CHECK (length(btrim(instructions)) > 0),
    source_url varchar(2048) NOT NULL DEFAULT '',
    source_note text NOT NULL DEFAULT ''
);
CREATE TABLE recipe_ingredients (
    recipe_id varchar(64) NOT NULL REFERENCES recipes(id),
    position integer NOT NULL CHECK (position >= 0),
    name varchar(255) NOT NULL CHECK (length(btrim(name)) > 0),
    amount varchar(40) NOT NULL CHECK (amount ~ '^[0-9]{1,12}(\.[0-9]{1,12})?$' AND amount::numeric > 0),
    unit varchar(40) NOT NULL CHECK (length(btrim(unit)) > 0),
    PRIMARY KEY (recipe_id, position)
);
CREATE TABLE week_plans (
    id varchar(64) PRIMARY KEY,
    version bigint NOT NULL DEFAULT 0,
    start_date date NOT NULL
);
CREATE TABLE plan_entries (
    plan_id varchar(64) NOT NULL REFERENCES week_plans(id),
    day_offset integer NOT NULL CHECK (day_offset BETWEEN 0 AND 6),
    recipe_id varchar(64) NOT NULL REFERENCES recipes(id),
    PRIMARY KEY (plan_id, day_offset)
);
CREATE INDEX plan_entries_recipe_idx ON plan_entries(recipe_id);
