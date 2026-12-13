-- Identidad ---------------------------------------------------------------
CREATE TABLE app_user (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    display_name VARCHAR(100) NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE linked_account (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id            BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    provider           VARCHAR(20) NOT NULL,
    external_id        VARCHAR(64) NOT NULL,
    profile_visibility VARCHAR(20) NOT NULL DEFAULT 'UNKNOWN',
    last_synced_at     TIMESTAMPTZ,
    sync_status        VARCHAR(20) NOT NULL DEFAULT 'NEVER',
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_linked_account_provider_external UNIQUE (provider, external_id)
);
CREATE INDEX ix_linked_account_user ON linked_account (user_id);

-- Catalogo (global, compartido) -------------------------------------------
CREATE TABLE game (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name              VARCHAR(300) NOT NULL,
    short_description TEXT,
    description       TEXT,
    release_date      DATE,
    is_free           BOOLEAN      NOT NULL DEFAULT FALSE,
    cover_url         TEXT,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE game_external_id (
    game_id     BIGINT      NOT NULL REFERENCES game (id) ON DELETE CASCADE,
    provider    VARCHAR(20) NOT NULL,
    external_id VARCHAR(64) NOT NULL,
    PRIMARY KEY (provider, external_id)
);
CREATE INDEX ix_game_external_id_game ON game_external_id (game_id);

CREATE TABLE genre (
    id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name VARCHAR(100) NOT NULL UNIQUE
);

CREATE TABLE tag (
    id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name VARCHAR(100) NOT NULL UNIQUE
);

CREATE TABLE game_genre (
    game_id  BIGINT NOT NULL REFERENCES game (id) ON DELETE CASCADE,
    genre_id BIGINT NOT NULL REFERENCES genre (id) ON DELETE CASCADE,
    PRIMARY KEY (game_id, genre_id)
);

CREATE TABLE game_tag (
    game_id BIGINT NOT NULL REFERENCES game (id) ON DELETE CASCADE,
    tag_id  BIGINT NOT NULL REFERENCES tag (id) ON DELETE CASCADE,
    PRIMARY KEY (game_id, tag_id)
);

-- Biblioteca --------------------------------------------------------------
CREATE TABLE library_entry (
    user_id                 BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    game_id                 BIGINT      NOT NULL REFERENCES game (id) ON DELETE CASCADE,
    playtime_minutes        INTEGER     NOT NULL DEFAULT 0 CHECK (playtime_minutes >= 0),
    playtime_2weeks_minutes INTEGER     NOT NULL DEFAULT 0 CHECK (playtime_2weeks_minutes >= 0),
    last_played_at          TIMESTAMPTZ,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, game_id)
);
CREATE INDEX ix_library_entry_game ON library_entry (game_id);

-- Serie temporal: una fila por usuario, juego y dia solo si cambio el tiempo jugado.
-- Particionada por mes. Las particiones futuras se crean con un job de mantenimiento
-- (ver docs/progress.md); la particion DEFAULT evita perder datos si falta alguna.
CREATE TABLE playtime_snapshot (
    user_id          BIGINT  NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    game_id          BIGINT  NOT NULL REFERENCES game (id) ON DELETE CASCADE,
    taken_on         DATE    NOT NULL,
    playtime_minutes INTEGER NOT NULL CHECK (playtime_minutes >= 0),
    PRIMARY KEY (user_id, game_id, taken_on)
) PARTITION BY RANGE (taken_on);

CREATE TABLE playtime_snapshot_default PARTITION OF playtime_snapshot DEFAULT;
CREATE TABLE playtime_snapshot_2026_12 PARTITION OF playtime_snapshot FOR VALUES FROM ('2026-12-01') TO ('2027-01-01');
CREATE TABLE playtime_snapshot_2027_01 PARTITION OF playtime_snapshot FOR VALUES FROM ('2027-01-01') TO ('2027-02-01');
CREATE TABLE playtime_snapshot_2027_02 PARTITION OF playtime_snapshot FOR VALUES FROM ('2027-02-01') TO ('2027-03-01');
CREATE TABLE playtime_snapshot_2027_03 PARTITION OF playtime_snapshot FOR VALUES FROM ('2027-03-01') TO ('2027-04-01');
CREATE TABLE playtime_snapshot_2027_04 PARTITION OF playtime_snapshot FOR VALUES FROM ('2027-04-01') TO ('2027-05-01');
CREATE TABLE playtime_snapshot_2027_05 PARTITION OF playtime_snapshot FOR VALUES FROM ('2027-05-01') TO ('2027-06-01');
CREATE TABLE playtime_snapshot_2027_06 PARTITION OF playtime_snapshot FOR VALUES FROM ('2027-06-01') TO ('2027-07-01');

-- Cola de trabajos de ingesta ---------------------------------------------
CREATE TABLE sync_job (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type         VARCHAR(40)  NOT NULL,
    subject_id   BIGINT       NOT NULL,
    priority     SMALLINT     NOT NULL DEFAULT 5,
    status       VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    attempts     INTEGER      NOT NULL DEFAULT 0,
    run_after    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    locked_by    VARCHAR(100),
    locked_until TIMESTAMPTZ,
    last_error   TEXT,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_sync_job_status CHECK (status IN ('PENDING', 'RUNNING', 'DONE', 'FAILED'))
);

-- Indice para buscar rapido lo pendiente.
CREATE INDEX ix_sync_job_pending ON sync_job (priority, run_after, id) WHERE status = 'PENDING';
-- Indice para recuperar trabajos cuyo worker murio.
CREATE INDEX ix_sync_job_running ON sync_job (locked_until) WHERE status = 'RUNNING';
-- Un mismo trabajo no puede estar encolado dos veces a la vez.
CREATE UNIQUE INDEX uq_sync_job_active ON sync_job (type, subject_id) WHERE status IN ('PENDING', 'RUNNING');
