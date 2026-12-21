package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.reports.IncomeDetailDtos.IncomeLine;
import ar.org.centroblancoynegro.gestion.reports.IncomeDetailDtos.LineAccount;
import ar.org.centroblancoynegro.gestion.reports.IncomeDetailDtos.LineFinancialAccount;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** Las líneas de ingreso del libro de caja (US-108). Solo lectura. */
@Repository
public class IncomeDetailRepository {

    /**
     * Lo que entró con cuenta de resultado: cobros, por cargo, e ingresos varios.
     * Las transferencias no tienen cuenta de resultado; los anulados no están en la vista.
     */
    private static final String FROM = """
            FROM v_cash_movements m
            JOIN accounts a ON a.id = m.result_account_id
            JOIN financial_accounts f ON f.id = m.financial_account_id
            WHERE m.direction = 'IN' AND m.result_account_id IS NOT NULL
              AND m.movement_date BETWEEN :from AND :to
            """;

    /**
     * Fecha y recibo; después, para que el orden sea total y una línea no cambie de
     * página entre dos pedidos, el movimiento y el cargo.
     */
    private static final String ORDER = """
             ORDER BY m.movement_date, m.reference COLLATE "C" NULLS LAST, m.source_type, m.source_id,
                      m.charge_id
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public IncomeDetailRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @param accountIds y {@code financialAccountIds}: vacío, todas */
    public record Filter(LocalDate from, LocalDate to, Set<Integer> accountIds, Set<Integer> financialAccountIds) {
    }

    public record Totals(long count, BigDecimal amount) {
    }

    public List<IncomeLine> find(Filter filter, int page, int size) {
        MapSqlParameterSource params = params(filter)
                .addValue("limit", size)
                .addValue("offset", (long) page * size);
        return query(" LIMIT :limit OFFSET :offset", filter, params);
    }

    /** Todas las líneas, en el mismo orden que las páginas (US-110). */
    public List<IncomeLine> findAll(Filter filter) {
        return query("", filter, params(filter));
    }

    private List<IncomeLine> query(String limit, Filter filter, MapSqlParameterSource params) {
        return jdbc.query("""
                SELECT m.movement_date, m.description, m.reference, m.amount,
                       a.id AS account_id, a.number_code, a.name AS account_name,
                       f.id AS financial_account_id, f.name AS financial_account_name
                """ + FROM + where(filter) + ORDER + limit, params,
                (rs, row) -> new IncomeLine(
                        rs.getObject("movement_date", LocalDate.class),
                        rs.getString("description"),
                        rs.getString("reference"),
                        rs.getBigDecimal("amount"),
                        new LineAccount(rs.getInt("account_id"), rs.getString("number_code"),
                                rs.getString("account_name")),
                        new LineFinancialAccount(rs.getInt("financial_account_id"),
                                rs.getString("financial_account_name"))));
    }

    /** Sobre todo el filtro, nunca sobre una página. */
    public Totals totals(Filter filter) {
        return jdbc.queryForObject("SELECT count(*) AS lines, coalesce(sum(m.amount), 0) AS amount "
                        + FROM + where(filter), params(filter),
                (rs, row) -> new Totals(rs.getLong("lines"), rs.getBigDecimal("amount")));
    }

    private static MapSqlParameterSource params(Filter filter) {
        return new MapSqlParameterSource("from", filter.from())
                .addValue("to", filter.to())
                .addValue("accountIds", filter.accountIds())
                .addValue("financialAccountIds", filter.financialAccountIds());
    }

    private static String where(Filter filter) {
        String where = "";
        if (!filter.accountIds().isEmpty()) {
            where += " AND m.result_account_id IN (:accountIds)";
        }
        if (!filter.financialAccountIds().isEmpty()) {
            where += " AND m.financial_account_id IN (:financialAccountIds)";
        }
        return where;
    }
}
