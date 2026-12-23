-- Counts the changes of a category, so that a change based on an older state is refused (DECISIONS.md D46).
ALTER TABLE categories ADD COLUMN version INT NOT NULL DEFAULT 0;
