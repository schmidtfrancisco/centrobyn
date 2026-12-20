package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.regex.Pattern;

/**
 * El período de un reporte, con las dos fechas incluidas. Sin fechas, el mes en
 * curso en la zona del club.
 *
 * @param from {@code null} si la fecha pedida no es válida
 * @param to   {@code null} si la fecha pedida no es válida
 */
record ReportPeriod(LocalDate from, LocalDate to) {

    /** {@code AAAA-MM-DD}: {@link LocalDate#parse} acepta además años de más de cuatro cifras. */
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    /**
     * @param from {@code AAAA-MM-DD}; {@code null}, el primer día del mes en curso
     * @param to   {@code AAAA-MM-DD}; {@code null}, el último día del mes en curso
     */
    static ReportPeriod of(String from, String to, Clock clock) {
        YearMonth month = YearMonth.now(clock.withZone(ClockConfig.CLUB_ZONE));
        return new ReportPeriod(from == null ? month.atDay(1) : parse(from),
                to == null ? month.atEndOfMonth() : parse(to));
    }

    /** Agrega {@code from} y {@code to} si falta alguna o si el rango está invertido. */
    void validate(List<String> fields) {
        boolean inverted = from != null && to != null && from.isAfter(to);
        if (from == null || inverted) {
            fields.add("from");
        }
        if (to == null || inverted) {
            fields.add("to");
        }
    }

    /** {@code null} si no es una fecha. */
    private static LocalDate parse(String date) {
        if (!DATE.matcher(date).matches()) {
            return null;
        }
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
