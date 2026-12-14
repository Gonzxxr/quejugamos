-- Juegos que solo se juegan con visor de realidad virtual (categoria "VR Only" de la tienda de Steam).
-- No se recomiendan: casi nadie tiene un visor. Con los datos reales aparecio Propagation VR en "solo gratis".
ALTER TABLE game_mode ADD COLUMN vr_only BOOLEAN NOT NULL DEFAULT FALSE;

-- Hasta ahora la categoria no se guardaba. Los juegos con el tag "VR" de la comunidad son los unicos que pueden
-- ser "VR Only" (el tag tambien lo tienen los que solo lo admiten, como Subnautica): vuelven a la cola para releer
-- su ficha. Mientras tanto no son candidatos (el recomendador solo usa fichas ENRICHED).
UPDATE game SET enrichment_status = 'PENDING', updated_at = now()
WHERE enrichment_status = 'ENRICHED'
  AND id IN (SELECT gt.game_id FROM game_tag gt JOIN tag t ON t.id = gt.tag_id WHERE t.name IN ('VR', 'Asymmetric VR'));
