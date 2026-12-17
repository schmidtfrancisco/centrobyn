package ar.org.centroblancoynegro.gestion.payments;

/**
 * Los talonarios de recibos. Cada serie tiene su prefijo: así un mismo número
 * puede estar en las tres y {@code receipt_number} sigue siendo único.
 */
public enum ReceiptSeries {
    /** Cobros en secretaría. */
    DESK("S"),
    /** Cobranza a domicilio. */
    COLLECTOR("C"),
    /** Ingresos varios. */
    INCOME("I");

    private final String prefix;

    ReceiptSeries(String prefix) {
        this.prefix = prefix;
    }

    /** {@code S-001248}. Con más de 6 cifras, completo. */
    public String format(long number) {
        return "%s-%06d".formatted(prefix, number);
    }
}
