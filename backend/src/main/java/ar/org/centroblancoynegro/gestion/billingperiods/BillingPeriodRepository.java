package ar.org.centroblancoynegro.gestion.billingperiods;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Lecturas de {@code billing_periods}, siempre del más viejo al más reciente. */
@Repository
public class BillingPeriodRepository {

    private static final String SELECT = """
            SELECT id, year, month, due_date, status::text AS status
            FROM billing_periods
            WHERE %s
            ORDER BY year, month
            """;

    private static final String BY_YEAR = SELECT.formatted("year = :year");

    private static final String BY_MONTHS = SELECT.formatted("year * 100 + month IN (:months)");

    private static final RowMapper<BillingPeriodResponse> PERIOD = (rs, row) -> new BillingPeriodResponse(
            rs.getInt("id"),
            rs.getInt("year"),
            rs.getInt("month"),
            rs.getDate("due_date").toLocalDate(),
            BillingPeriodStatus.valueOf(rs.getString("status")));

    private final NamedParameterJdbcTemplate jdbc;

    public BillingPeriodRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<BillingPeriodResponse> findByYear(int year) {
        return jdbc.query(BY_YEAR, Map.of("year", year), PERIOD);
    }

    /** Los que existen de esos meses; los que faltan no vienen. */
    public List<BillingPeriodResponse> findByMonths(Collection<YearMonth> months) {
        return findByMonths(BY_MONTHS, months);
    }

    /**
     * Igual, y además nadie los puede cambiar (el vencimiento, o el estado al
     * generar el mes) hasta el final de la transacción.
     */
    public List<BillingPeriodResponse> findByMonthsForShare(Collection<YearMonth> months) {
        return findByMonths(BY_MONTHS + " FOR SHARE", months);
    }

    private List<BillingPeriodResponse> findByMonths(String sql, Collection<YearMonth> months) {
        if (months.isEmpty()) {
            return List.of();
        }
        List<Integer> keys = months.stream().map(month -> month.getYear() * 100 + month.getMonthValue()).toList();
        return jdbc.query(sql, Map.of("months", keys), PERIOD);
    }
}
