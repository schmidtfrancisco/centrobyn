package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsRepository;
import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import ar.org.centroblancoynegro.gestion.export.ExportFormat;
import ar.org.centroblancoynegro.gestion.export.ExportText;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.AppliedFilter;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.Heading;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Lo común a las exportaciones de los reportes contables (US-110): el formato pedido,
 * el nombre del archivo, el encabezado del PDF y los nombres de lo filtrado. No escribe
 * nada.
 */
@Component
class ReportExportSupport {

    private final ClubSettingsRepository clubSettings;
    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    ReportExportSupport(ClubSettingsRepository clubSettings, NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.clubSettings = clubSettings;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Lo pedido, ya validado. */
    record Request(ExportFormat format, ReportPeriod period) {
    }

    /**
     * Valida el formato y el período; los demás campos inválidos los suma quien llama
     * en {@code fields}, así el rechazo los nombra todos juntos.
     */
    Request request(String format, String from, String to, List<String> fields) {
        Optional<ExportFormat> parsed = ExportFormat.fromParam(format);
        if (parsed.isEmpty()) {
            fields.add("format");
        }
        ReportPeriod period = ReportPeriod.of(from, to, clock);
        period.validate(fields);
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
        return new Request(parsed.orElseThrow(), period);
    }

    static ApiException nothingToExport() {
        return new ApiException(ApiProblem.of(409, "No hay movimientos para exportar", "NOTHING_TO_EXPORT"));
    }

    /** {@code ingresos-y-egresos_2026-07-01_2026-07-31.pdf}. */
    static String fileName(String report, Request request) {
        return report + "_" + request.period().from() + "_" + request.period().to() + "."
                + request.format().extension();
    }

    /** El encabezado del PDF, con la fecha y la hora de ahora en la zona del club. */
    Heading heading(String fileName, String title, AuthenticatedUser user, String summary,
                    List<AppliedFilter> filters) {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(ClockConfig.CLUB_ZONE));
        return new Heading(fileName, clubSettings.find().clubName(), title, now,
                user.getLastName() + ", " + user.getFirstName(), summary, filters);
    }

    static AppliedFilter period(ReportPeriod period) {
        return new AppliedFilter("Período", ExportText.period(period.from(), period.to()));
    }

    /** Una cuenta del plan, con su tipo. */
    record PlanAccount(Integer id, String numberCode, String name, String type) {
    }

    /** Las cuentas del plan pedidas, por número. */
    List<PlanAccount> planAccounts(Collection<Integer> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.query("""
                SELECT id, number_code, name, account_type FROM accounts WHERE id IN (:ids)
                ORDER BY regexp_replace(regexp_replace(number_code, '(\\d+)', repeat('0', 20) || '\\1', 'g'),
                                        '\\d*(\\d{20})', '\\1', 'g') COLLATE "C", number_code
                """, new MapSqlParameterSource("ids", ids),
                (rs, row) -> new PlanAccount(rs.getInt("id"), rs.getString("number_code"), rs.getString("name"),
                        rs.getString("account_type")));
    }

    /** Los nombres de las cuentas financieras pedidas, por nombre. */
    List<String> financialAccountNames(Collection<Integer> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.queryForList("SELECT name FROM financial_accounts WHERE id IN (:ids) ORDER BY name",
                new MapSqlParameterSource("ids", ids), String.class);
    }

    /** «todas» o la lista de las elegidas. */
    static String chosen(List<String> names) {
        return names.isEmpty() ? "todas" : String.join(", ", names);
    }

    static List<String> accountLabels(List<PlanAccount> accounts) {
        List<String> labels = new ArrayList<>();
        for (PlanAccount account : accounts) {
            labels.add(account.numberCode() + " " + account.name());
        }
        return labels;
    }
}
