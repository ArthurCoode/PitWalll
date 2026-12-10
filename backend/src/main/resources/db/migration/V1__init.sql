-- Esquema inicial do Pit Wall (ver docs/plano.md, seção 7).
-- Tabelas de referência e por volta são PostgreSQL normal; séries temporais são hypertables.
-- Toda tabela tem uma chave natural para o import ser idempotente (INSERT ... ON CONFLICT DO NOTHING).

CREATE EXTENSION IF NOT EXISTS timescaledb;

-- ---------------------------------------------------------------------------
-- Referência
-- ---------------------------------------------------------------------------

CREATE TABLE sessions (
    session_key   INT PRIMARY KEY,
    meeting_key   INT         NOT NULL,
    year          INT         NOT NULL,
    circuit       TEXT        NOT NULL,
    session_type  TEXT        NOT NULL,      -- Race, Qualifying, Sprint...
    date_start    TIMESTAMPTZ NOT NULL,
    date_end      TIMESTAMPTZ NOT NULL,
    imported_at   TIMESTAMPTZ
);

CREATE INDEX idx_sessions_meeting ON sessions (meeting_key);

CREATE TABLE drivers (
    session_key    INT  NOT NULL REFERENCES sessions,
    driver_number  INT  NOT NULL,
    name_acronym   TEXT,
    full_name      TEXT,
    team_name      TEXT,
    team_colour    TEXT,
    PRIMARY KEY (session_key, driver_number)
);

CREATE TABLE import_jobs (
    id           UUID PRIMARY KEY,
    session_key  INT         NOT NULL REFERENCES sessions,
    status       TEXT        NOT NULL CHECK (status IN ('PENDING', 'RUNNING', 'DONE', 'FAILED')),
    endpoint     TEXT,                       -- etapa atual
    cursor_ts    TIMESTAMPTZ,                -- onde parou (para retomar)
    error        TEXT,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_import_jobs_session ON import_jobs (session_key);

-- ---------------------------------------------------------------------------
-- Dados por volta / por stint
-- ---------------------------------------------------------------------------

CREATE TABLE laps (
    session_key     INT NOT NULL REFERENCES sessions,
    driver_number   INT NOT NULL,
    lap_number      INT NOT NULL,
    date_start      TIMESTAMPTZ,
    lap_duration    NUMERIC(8, 3),
    sector1         NUMERIC(7, 3),
    sector2         NUMERIC(7, 3),
    sector3         NUMERIC(7, 3),
    is_pit_out_lap  BOOLEAN,
    PRIMARY KEY (session_key, driver_number, lap_number)
);

CREATE TABLE stints (
    session_key        INT NOT NULL REFERENCES sessions,
    driver_number      INT NOT NULL,
    stint_number       INT NOT NULL,
    compound           TEXT,
    lap_start          INT,
    lap_end            INT,
    tyre_age_at_start  INT,
    PRIMARY KEY (session_key, driver_number, stint_number)
);

CREATE TABLE pit_stops (
    session_key    INT NOT NULL REFERENCES sessions,
    driver_number  INT NOT NULL,
    lap_number     INT NOT NULL,
    ts             TIMESTAMPTZ NOT NULL,
    pit_duration   NUMERIC(7, 3),
    PRIMARY KEY (session_key, driver_number, lap_number)
);

-- ---------------------------------------------------------------------------
-- Séries temporais (hypertables)
-- Em hypertables, toda UNIQUE precisa incluir a coluna de particionamento (ts).
-- ---------------------------------------------------------------------------

CREATE TABLE car_location (
    ts             TIMESTAMPTZ NOT NULL,
    session_key    INT         NOT NULL,
    driver_number  INT         NOT NULL,
    x INT, y INT, z INT,
    UNIQUE (session_key, driver_number, ts)
);
SELECT create_hypertable('car_location', by_range('ts'));

CREATE TABLE car_data (
    ts             TIMESTAMPTZ NOT NULL,
    session_key    INT         NOT NULL,
    driver_number  INT         NOT NULL,
    speed          INT,
    rpm            INT,
    n_gear         INT,
    throttle       INT,
    brake          INT,
    drs            INT,                      -- não existe a partir de 2026; fica NULL
    UNIQUE (session_key, driver_number, ts)
);
SELECT create_hypertable('car_data', by_range('ts'));

CREATE TABLE intervals (
    ts               TIMESTAMPTZ NOT NULL,
    session_key      INT         NOT NULL,
    driver_number    INT         NOT NULL,
    gap_to_leader    NUMERIC(8, 3),          -- NULL quando a API manda texto (ex.: "+1 LAP")
    interval_ahead   NUMERIC(8, 3),
    laps_down        INT,                    -- preenchido quando o piloto está uma ou mais voltas atrás
    UNIQUE (session_key, driver_number, ts)
);
SELECT create_hypertable('intervals', by_range('ts'));

CREATE TABLE positions (
    ts             TIMESTAMPTZ NOT NULL,
    session_key    INT         NOT NULL,
    driver_number  INT         NOT NULL,
    position       INT         NOT NULL,
    UNIQUE (session_key, driver_number, ts)
);
SELECT create_hypertable('positions', by_range('ts'));

CREATE TABLE weather (
    ts                 TIMESTAMPTZ NOT NULL,
    session_key        INT         NOT NULL,
    air_temperature    NUMERIC(5, 2),
    track_temperature  NUMERIC(5, 2),
    humidity           NUMERIC(5, 2),
    pressure           NUMERIC(7, 2),
    rainfall           BOOLEAN,
    wind_speed         NUMERIC(5, 2),
    wind_direction     INT,
    UNIQUE (session_key, ts)
);
SELECT create_hypertable('weather', by_range('ts'));

CREATE TABLE race_control (
    ts             TIMESTAMPTZ NOT NULL,
    session_key    INT         NOT NULL,
    category       TEXT,
    flag           TEXT,
    scope          TEXT,
    sector         INT,
    lap_number     INT,
    driver_number  INT,
    message        TEXT        NOT NULL,
    UNIQUE (session_key, ts, message)
);
SELECT create_hypertable('race_control', by_range('ts'));
