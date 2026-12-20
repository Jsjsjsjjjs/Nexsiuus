-- NEXUS shared PvP data migration v1.
-- Additive only: existing ranked_stats/ranked_matches/ranked_rivalries tables are untouched.
-- Review storage/retention requirements before production deployment.
CREATE TABLE IF NOT EXISTS nexus_players (
  uuid CHAR(36) NOT NULL PRIMARY KEY,
  last_known_name VARCHAR(16) NULL,
  first_seen TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  last_seen TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS nexus_mode_ratings (
  player_uuid CHAR(36) NOT NULL,
  mode_id VARCHAR(48) NOT NULL,
  rating INT NOT NULL DEFAULT 1000,
  wins INT UNSIGNED NOT NULL DEFAULT 0,
  losses INT UNSIGNED NOT NULL DEFAULT 0,
  matches_played INT UNSIGNED NOT NULL DEFAULT 0,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (player_uuid, mode_id),
  KEY idx_mode_rating (mode_id, rating DESC),
  CONSTRAINT fk_nexus_rating_player FOREIGN KEY (player_uuid) REFERENCES nexus_players(uuid) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS nexus_matches (
  match_id CHAR(36) NOT NULL PRIMARY KEY,
  mode_id VARCHAR(48) NOT NULL,
  map_id VARCHAR(64) NOT NULL,
  backend_id VARCHAR(64) NOT NULL,
  queue_type ENUM('ranked','unranked','casual') NOT NULL,
  state ENUM('created','active','completed','cancelled','failed') NOT NULL,
  started_at TIMESTAMP NULL,
  ended_at TIMESTAMP NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_mode_recent (mode_id, created_at),
  KEY idx_match_state (state, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS nexus_match_participants (
  match_id CHAR(36) NOT NULL,
  player_uuid CHAR(36) NOT NULL,
  team_id VARCHAR(32) NULL,
  result ENUM('win','loss','draw','abandoned','unknown') NOT NULL DEFAULT 'unknown',
  rating_before INT NULL,
  rating_after INT NULL,
  kills INT UNSIGNED NOT NULL DEFAULT 0,
  deaths INT UNSIGNED NOT NULL DEFAULT 0,
  PRIMARY KEY (match_id, player_uuid),
  KEY idx_participant_recent (player_uuid, match_id),
  CONSTRAINT fk_nexus_participant_match FOREIGN KEY (match_id) REFERENCES nexus_matches(match_id) ON DELETE CASCADE,
  CONSTRAINT fk_nexus_participant_player FOREIGN KEY (player_uuid) REFERENCES nexus_players(uuid) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS nexus_admin_audit (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  actor_uuid CHAR(36) NULL,
  action VARCHAR(96) NOT NULL,
  target VARCHAR(128) NULL,
  details JSON NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_audit_recent (created_at),
  KEY idx_audit_actor (actor_uuid, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS nexus_schema_version (
  version INT NOT NULL PRIMARY KEY,
  description VARCHAR(255) NOT NULL,
  applied_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT IGNORE INTO nexus_schema_version(version, description) VALUES (1, 'Additive shared player, mode rating, match and audit tables');
