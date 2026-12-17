USE university_db;

-- Additive migration: existing course rows are preserved and receive NULL schedule values.
ALTER TABLE Courses ADD COLUMN schedule VARCHAR(255) NULL;
