-- Reference only: the server creates these tables automatically on startup.
-- Database and role were created with:
--   CREATE ROLE rekkt LOGIN PASSWORD '...';
--   CREATE DATABASE rekkt OWNER rekkt;

CREATE TABLE IF NOT EXISTS players (
    id            SERIAL PRIMARY KEY,
    name          VARCHAR(16) NOT NULL,
    name_key      VARCHAR(16) NOT NULL UNIQUE,   -- lowercase name
    password_hash TEXT NOT NULL,                 -- pbkdf2$iterations$salt$hash
    room_id       VARCHAR(32) NOT NULL,
    level         INT NOT NULL DEFAULT 1,
    xp            INT NOT NULL DEFAULT 0,
    hp            INT NOT NULL,
    max_hp        INT NOT NULL,
    gold          INT NOT NULL DEFAULT 0,
    wielded_item  VARCHAR(32),
    color         BOOLEAN NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_seen     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS player_items (
    player_id INT NOT NULL REFERENCES players(id) ON DELETE CASCADE,
    slot      INT NOT NULL,
    item_id   VARCHAR(32) NOT NULL,
    PRIMARY KEY (player_id, slot)
);
