-- Embeddings de los juegos (D-29): un vector por juego que resume su significado (generos, tags y descripcion).
-- Son unos miles de vectores de 384 numeros: se comparan en memoria, no hace falta pgvector.
-- text_hash dice con que texto se calculo; si la ficha o los tags cambian, el vector se rehace solo.
CREATE TABLE game_embedding (
    game_id    BIGINT       PRIMARY KEY REFERENCES game (id) ON DELETE CASCADE,
    model      VARCHAR(100) NOT NULL,
    text_hash  CHAR(64)     NOT NULL,
    embedding  REAL[]       NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
