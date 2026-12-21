package ar.org.centroblancoynegro.gestion.export;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Cómo se escriben fechas, importes y cantidades en los PDF: igual que en pantalla. */
public final class ExportText {

    public static final Locale LOCALE = Locale.forLanguageTag("es-AR");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu");

    private ExportText() {
    }

    public static String date(LocalDate date) {
        return date.format(DATE);
    }

    /** {@code 01/07/2026 – 31/07/2026}. */
    public static String period(LocalDate from, LocalDate to) {
        return date(from) + " – " + date(to);
    }

    /**
     * Pesos con punto de miles; los centavos, solo si no son cero: {@code $86.300},
     * {@code $1.200,25}. Negativo: {@code -$300}.
     */
    public static String money(BigDecimal value) {
        BigDecimal cents = value.abs().setScale(2, RoundingMode.HALF_UP);
        BigDecimal integer = cents.setScale(0, RoundingMode.DOWN);
        int decimals = cents.subtract(integer).movePointRight(2).intValueExact();
        String text = "$" + NumberFormat.getIntegerInstance(LOCALE).format(integer.toBigIntegerExact())
                + (decimals == 0 ? "" : ",%02d".formatted(decimals));
        return cents.signum() != 0 && value.signum() < 0 ? "-" + text : text;
    }

    /** {@code 2.431}. */
    public static String count(long value) {
        return NumberFormat.getIntegerInstance(LOCALE).format(value);
    }
}
