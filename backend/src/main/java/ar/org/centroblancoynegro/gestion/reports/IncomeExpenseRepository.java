package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.reports.IncomeExpenseDtos.AccountAmount;
import ar.org.centroblancoynegro.gestion.reports.IncomeExpenseDtos.ReportAccount;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** Lo que entró y salió en cada cuenta del plan, desde el libro de caja (US-107). Solo lectura. */
@Repository
public class IncomeExpenseRepository {

    /**
     * Por segmento, como en el plan de cuentas: 4.1.9 va antes que 4.1.10. Cada grupo
     * de cifras se completa con ceros hasta 20, el largo máximo de un número.
     */
    private static final String BY_NUMBER = """
            regexp_replace(regexp_replace(a.number_code, '(\\d+)', repeat('0', 20) || '\\1', 'g'),
                           '\\d*(\\d{20})', '\\1', 'g') COLLATE "C", a.number_code
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public IncomeExpenseRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @param income si la plata entró ({@code true}) o salió de la cuenta */
    public record DirectionAmount(boolean income, AccountAmount item) {
    }

    /**
     * Recursos y gastos se separan por el sentido del movimiento y no por el tipo
     * actual de la cuenta: así un mes pasado no cambia si después se modifica la cuenta.
     *
     * @param accountIds vacío: todas
     */
    public List<DirectionAmount> find(LocalDate from, LocalDate to, Set<Integer> accountIds) {
        MapSqlParameterSource params = new MapSqlParameterSource("from", from).addValue("to", to);
        String filter = "";
        if (!accountIds.isEmpty()) {
            filter = " AND a.id IN (:accountIds)";
            params.addValue("accountIds", accountIds);
        }
        // Las transferencias no tienen cuenta de resultado: quedan afuera.
        return jdbc.query("""
                SELECT m.direction, a.id, a.number_code, a.name, a.is_active, sum(m.amount) AS amount
                FROM v_cash_movements m
                JOIN accounts a ON a.id = m.result_account_id
                WHERE m.result_account_id IS NOT NULL AND m.movement_date BETWEEN :from AND :to
                """ + filter + " GROUP BY m.direction, a.id ORDER BY " + BY_NUMBER, params,
                (rs, row) -> new DirectionAmount(rs.getString("direction").equals("IN"), new AccountAmount(
                        new ReportAccount(rs.getInt("id"), rs.getString("number_code"), rs.getString("name"),
                                rs.getBoolean("is_active")),
                        rs.getBigDecimal("amount"))));
    }
}
