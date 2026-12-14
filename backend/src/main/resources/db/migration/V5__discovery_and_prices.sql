-- Descubrimiento: catalogo de juegos populares (no solo los de las bibliotecas), tags de la comunidad,
-- resenas y precios en Argentina.

-- Popularidad y calidad, de SteamSpy. owners_estimate es el limite inferior del rango que publica
-- ("5,000,000 .. 10,000,000" -> 5000000).
ALTER TABLE game
    ADD COLUMN owners_estimate  BIGINT CHECK (owners_estimate >= 0),
    ADD COLUMN positive_reviews INTEGER CHECK (positive_reviews >= 0),
    ADD COLUMN negative_reviews INTEGER CHECK (negative_reviews >= 0),
    ADD COLUMN tags_status      VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN tags_at          TIMESTAMPTZ,
    ADD CONSTRAINT ck_game_tags_status CHECK (tags_status IN ('PENDING', 'DONE', 'UNAVAILABLE'));

CREATE INDEX ix_game_owners_estimate ON game (owners_estimate DESC NULLS LAST);
CREATE INDEX ix_game_tags_status ON game (tags_status, tags_at);

-- Cuantos votos tiene cada tag en ese juego: "Roguelike" con 1200 votos pesa mas que "2D" con 50.
ALTER TABLE game_tag ADD COLUMN votes INTEGER NOT NULL DEFAULT 0 CHECK (votes >= 0);

-- Las salas ya no fijan filtros: el presupuesto y los modos se eligen en cada pedido.
ALTER TABLE room DROP COLUMN free_only;

-- Precios -----------------------------------------------------------------
-- Steam cobra en USD en Argentina. El precio en pesos no se guarda: se calcula al leer con la cotizacion
-- y los impuestos vigentes, asi un cambio de impuestos corrige todo sin migrar datos.
CREATE TABLE price_current (
    game_id            BIGINT      NOT NULL REFERENCES game (id) ON DELETE CASCADE,
    region             VARCHAR(10) NOT NULL,
    final_usd_cents    INTEGER     NOT NULL CHECK (final_usd_cents >= 0),
    initial_usd_cents  INTEGER     NOT NULL CHECK (initial_usd_cents >= 0),
    discount_percent   SMALLINT    NOT NULL DEFAULT 0 CHECK (discount_percent BETWEEN 0 AND 100),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (game_id, region)
);
CREATE INDEX ix_price_current_updated ON price_current (region, updated_at);

-- Historial: una fila solo cuando el precio cambia (ofertas). Volumen chico, sin particionar por ahora.
CREATE TABLE price_history (
    game_id           BIGINT      NOT NULL REFERENCES game (id) ON DELETE CASCADE,
    region            VARCHAR(10) NOT NULL,
    final_usd_cents   INTEGER     NOT NULL,
    discount_percent  SMALLINT    NOT NULL,
    observed_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_price_history_game ON price_history (game_id, region, observed_at);

CREATE TABLE fx_rate (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source      VARCHAR(40)   NOT NULL,
    pair        VARCHAR(10)   NOT NULL,
    rate        NUMERIC(14,4) NOT NULL CHECK (rate > 0),
    observed_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX ix_fx_rate_latest ON fx_rate (pair, observed_at DESC);

-- Impuestos como datos con vigencia. Se suman sobre el precio en pesos al dolar oficial (cada percepcion se
-- calcula sobre la misma base; no se componen). jurisdiction: AR = nacional, AR-B = Buenos Aires.
CREATE TABLE tax_rule (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    region       VARCHAR(10)  NOT NULL,
    jurisdiction VARCHAR(10)  NOT NULL,
    name         VARCHAR(100) NOT NULL,
    rate         NUMERIC(6,4) NOT NULL CHECK (rate >= 0),
    applies_from DATE         NOT NULL,
    applies_to   DATE,
    CHECK (applies_to IS NULL OR applies_to > applies_from)
);

-- Carga inicial (decision de Gonza, 13 dic 2026): dolar tarjeta + IVA + IIBB Buenos Aires.
-- El dolar tarjeta es el oficial + 30% de percepcion de Ganancias; se expresa asi para no componer impuestos.
-- A verificar contra Steamcito / el resumen de la tarjeta.
INSERT INTO tax_rule (region, jurisdiction, name, rate, applies_from) VALUES
    ('AR', 'AR',   'Percepción de Ganancias (dólar tarjeta)', 0.30, DATE '2026-01-01'),
    ('AR', 'AR',   'IVA servicios digitales',                 0.21, DATE '2026-01-01'),
    ('AR', 'AR-B', 'Percepción IIBB Buenos Aires',            0.02, DATE '2026-01-01');
