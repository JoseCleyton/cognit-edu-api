-- Runs once, on first initialization of the data volume.
-- Installed in "public", which stays on every tenant's search_path.
CREATE EXTENSION IF NOT EXISTS vector;
