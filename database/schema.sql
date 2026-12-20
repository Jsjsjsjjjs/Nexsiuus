CREATE DATABASE IF NOT EXISTS nexus CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
-- Use separate credentials for game servers and the public website.
CREATE USER IF NOT EXISTS 'nexus'@'%' IDENTIFIED BY 'CHANGE_THIS_GAME_PASSWORD';
CREATE USER IF NOT EXISTS 'nexus_web'@'%'  IDENTIFIED BY 'CHANGE_THIS_WEB_PASSWORD';
-- '%' is only safe if MySQL is firewalled to your game servers and web host. Prefer exact hosts.
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, INDEX, ALTER ON nexus.* TO 'nexus'@'%';
GRANT SELECT ON nexus.* TO 'nexus_web'@'%' ;
FLUSH PRIVILEGES;
USE nexus;
CREATE TABLE IF NOT EXISTS ranked_stats (
  uuid VARCHAR(36) NOT NULL, name VARCHAR(16) NOT NULL, kit VARCHAR(32) NOT NULL,
  rating INT NOT NULL DEFAULT 1000, wins INT NOT NULL DEFAULT 0, losses INT NOT NULL DEFAULT 0,
  streak INT NOT NULL DEFAULT 0, best_streak INT NOT NULL DEFAULT 0,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY(uuid,kit), INDEX ladder(kit,rating)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS ranked_matches (
  id BIGINT AUTO_INCREMENT PRIMARY KEY, kit VARCHAR(32) NOT NULL,
  winner_uuid VARCHAR(36) NOT NULL, loser_uuid VARCHAR(36) NOT NULL,
  winner_rating_change INT NOT NULL, loser_rating_change INT NOT NULL,
  played_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, INDEX recent(played_at), INDEX kit_recent(kit,played_at)
) ENGINE=InnoDB;

-- Head-to-head records. UUID ordering is canonical (player_a < player_b).
CREATE TABLE IF NOT EXISTS ranked_rivalries (
  player_a VARCHAR(36) NOT NULL, player_b VARCHAR(36) NOT NULL, kit VARCHAR(32) NOT NULL,
  games INT NOT NULL DEFAULT 0, a_wins INT NOT NULL DEFAULT 0, b_wins INT NOT NULL DEFAULT 0,
  last_winner VARCHAR(36) NOT NULL, last_played TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY(player_a,player_b,kit), INDEX rivalry_recent(kit,last_played)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS network_seasons (
  season_id INT NOT NULL AUTO_INCREMENT PRIMARY KEY, season_name VARCHAR(64) NOT NULL,
  starts_at DATETIME NOT NULL, ends_at DATETIME NOT NULL, status ENUM('UPCOMING','ACTIVE','ENDED') NOT NULL DEFAULT 'UPCOMING',
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, INDEX season_status(status,starts_at)
) ENGINE=InnoDB;


-- Live match registry. Game backends publish short-lived heartbeats; the website
-- only displays rows whose heartbeat is recent, so crashed backends age out.
CREATE TABLE IF NOT EXISTS live_matches (
  match_id VARCHAR(64) NOT NULL PRIMARY KEY,
  game VARCHAR(24) NOT NULL,
  mode VARCHAR(32) NOT NULL,
  backend VARCHAR(64) NOT NULL,
  map_name VARCHAR(64) NOT NULL DEFAULT '',
  state ENUM('WAITING','STARTING','PLAYING','ENDING','FINISHED') NOT NULL DEFAULT 'WAITING',
  players INT UNSIGNED NOT NULL DEFAULT 0,
  max_players INT UNSIGNED NOT NULL DEFAULT 0,
  started_at DATETIME NULL,
  heartbeat_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  INDEX live_state_heartbeat(state,heartbeat_at),
  INDEX live_game_mode(game,mode,state)
) ENGINE=InnoDB;
