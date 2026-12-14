-- Verificado por Gonza el 14 dic 2026: US$ 10 en Steam se pagan $ 20.026 con cualquier tarjeta,
-- con el dolar oficial a 1.655. 10 x 1.655 x 1,21 = 20.025,5: hoy solo se cobra el IVA del 21%.
-- La percepcion de Ganancias (30%) y la de IIBB Buenos Aires (2%) de V5 nunca estuvieron en ese precio:
-- fueron una carga equivocada, no impuestos que vencieron, por eso se borran en vez de cerrarles la vigencia.
-- Si vuelve un impuesto, se agrega una fila nueva con su applies_from.
DELETE FROM tax_rule
WHERE region = 'AR'
  AND name IN ('Percepción de Ganancias (dólar tarjeta)', 'Percepción IIBB Buenos Aires');
