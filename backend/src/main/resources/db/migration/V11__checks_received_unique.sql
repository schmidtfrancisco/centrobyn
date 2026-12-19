-- Un cheque recibido no se puede cargar dos veces mientras siga vigente.
-- Uno anulado (US-52) no bloquea: se puede volver a cargar al rehacer el cobro.
-- Sin el CUIT: el criterio es banco y número, y con el CUIT opcional en la
-- clave, la misma carga con y sin CUIT pasaba.
DROP INDEX ux_checks_received;

CREATE UNIQUE INDEX ux_checks_received
    ON checks (bank_name, check_number)
    WHERE direction = 'RECEIVED' AND status <> 'CANCELLED';