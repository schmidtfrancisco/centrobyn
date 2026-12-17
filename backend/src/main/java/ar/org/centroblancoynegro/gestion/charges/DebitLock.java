package ar.org.centroblancoynegro.gestion.charges;

/**
 * El bloqueo de un cargo por débito automático. No se marca en el cargo: está
 * bloqueado mientras figure en una línea sin respuesta de un lote ya presentado
 * al banco. Un lote en borrador o ya procesado no bloquea.
 */
public final class DebitLock {

    /** Condición SQL sobre el cargo {@code c}. */
    public static final String CONDITION = """
            EXISTS (SELECT 1
                    FROM debit_batch_item_charges ic
                    JOIN debit_batch_items i ON i.id = ic.debit_batch_item_id
                    JOIN debit_batches b ON b.id = i.debit_batch_id
                    WHERE ic.charge_id = c.id
                      AND i.result = 'PENDING'
                      AND b.status = 'PRESENTED')""";

    private DebitLock() {
    }
}
