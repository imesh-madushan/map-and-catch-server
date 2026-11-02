-- The live sign-ins of each player. The id is the token id, so a token only works while its row is active.
CREATE TABLE player_session (
    id VARCHAR(36) PRIMARY KEY,
    player_id BIGINT NOT NULL REFERENCES player(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_seen_at TIMESTAMP WITH TIME ZONE NOT NULL,
    ip VARCHAR(45) NOT NULL,
    location VARCHAR(200) NOT NULL DEFAULT '',
    device VARCHAR(100) NOT NULL,
    revoked_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX ix_player_session_player ON player_session(player_id, created_at DESC);
