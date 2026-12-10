CREATE TABLE IF NOT EXISTS map_versions (
    id INTEGER PRIMARY KEY,
    fingerprint TEXT NOT NULL UNIQUE,
    encoding_version INTEGER NOT NULL CHECK (encoding_version = 1),
    snapshot BLOB NOT NULL,
    created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS comparison_sessions (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    map_version_id INTEGER NOT NULL REFERENCES map_versions(id),
    session_token INTEGER NOT NULL CHECK (session_token > 0),
    name TEXT NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
    started_at TEXT NOT NULL,
    saved_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS runs (
    id INTEGER PRIMARY KEY,
    comparison_id INTEGER NOT NULL REFERENCES comparison_sessions(id),
    side INTEGER NOT NULL CHECK (side IN (0, 1)),
    algorithm TEXT NOT NULL CHECK (algorithm IN ('BFS', 'DFS', 'DIJKSTRA', 'ASTAR')),
    implementation_version TEXT NOT NULL,
    outcome TEXT NOT NULL CHECK (outcome IN ('FOUND', 'NO_PATH', 'CANCELLED', 'ERROR')),
    path BLOB NOT NULL,
    moves INTEGER,
    cost INTEGER,
    explored INTEGER NOT NULL CHECK (explored >= 0),
    elapsed_nanos INTEGER NOT NULL CHECK (elapsed_nanos >= 0),
    error_message TEXT,
    UNIQUE (comparison_id, side),
    CHECK ((outcome = 'FOUND' AND moves IS NOT NULL AND moves >= 0 AND cost IS NOT NULL AND cost >= 0)
        OR (outcome <> 'FOUND' AND moves IS NULL AND cost IS NULL)),
    CHECK ((outcome = 'ERROR' AND error_message IS NOT NULL AND length(trim(error_message)) > 0)
        OR (outcome <> 'ERROR' AND error_message IS NULL))
);

CREATE INDEX IF NOT EXISTS sessions_by_map ON comparison_sessions(map_version_id);
