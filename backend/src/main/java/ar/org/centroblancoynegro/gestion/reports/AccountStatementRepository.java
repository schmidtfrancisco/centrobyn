package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.reports.AccountStatementDtos.CounterpartAccount;
import ar.org.centroblancoynegro.gestion.reports.AccountStatementDtos.StatementAccount;
import ar.org.centroblancoynegro.gestion.reports.AccountStatementDtos.StatementLine;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * El libro de una cuenta financiera (US-109). Solo lectura.
 *
 * <p>Saldo al cierre de un día X = saldo de arranque (si X es igual o posterior a su
 * fecha) + entradas − salidas con fecha hasta X: el mismo método que el saldo del
 * listado de cuentas (US-67), con la fecha como parámetro.
 */
@Repository
public class AccountStatementRepository {

    /**
     * Cada línea de la cuenta hasta {@code :to}, con su importe con signo. Un recibo
     * viene en la vista una vez por cargo: se junta en una línea por el total del
     * recibo, lo mismo que suma la US-67. El saldo de arranque no está en la vista: es
     * una línea propia, primera de su día ({@code kind} 0); después van las entradas (1)
     * y las salidas (2). Los anulados no están en la vista.
     */
    private static final String LINES = """
            WITH moves AS (
                SELECT m.movement_date AS line_date,
                       CASE m.direction WHEN 'IN' THEN 1 ELSE 2 END AS kind,
                       m.source_type, m.source_id,
                       MIN(m.description) AS description,
                       MIN(m.reference) AS reference,
                       CASE WHEN m.source_type = 'PAYMENT' THEN MIN(p.total_amount) ELSE SUM(m.amount) END AS amount
                FROM v_cash_movements m
                LEFT JOIN payments p ON m.source_type = 'PAYMENT' AND p.id = m.source_id
                WHERE m.financial_account_id = :account AND m.movement_date <= :to
                GROUP BY m.movement_date, m.direction, m.source_type, m.source_id
            ),
            lines AS (
                SELECT line_date, kind, source_type, source_id, description, reference,
                       CASE kind WHEN 1 THEN amount ELSE -amount END AS signed
                FROM moves
                UNION ALL
                SELECT fa.opening_date, 0, 'OPENING', 0, NULL, NULL, fa.opening_balance
                FROM financial_accounts fa
                WHERE fa.id = :account AND fa.opening_date <= :to AND fa.opening_balance <> 0
            )
            """;

    /**
     * Fecha, saldo de arranque, entradas y salidas; después, para que el orden sea
     * total y ninguna línea se repita o se pierda entre páginas, el tipo y el id.
     */
    private static final String ORDER = "line_date, kind, source_type, source_id";

    private final NamedParameterJdbcTemplate jdbc;

    public AccountStatementRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Activa o inactiva. */
    public Optional<StatementAccount> account(Integer id) {
        return jdbc.query("SELECT id, name, is_active FROM financial_accounts WHERE id = :id",
                new MapSqlParameterSource("id", id),
                (rs, row) -> new StatementAccount(rs.getInt("id"), rs.getString("name"),
                        rs.getBoolean("is_active"))).stream().findFirst();
    }

    /**
     * @param openingBalance el saldo al cierre del día anterior a {@code from}
     * @param totalIn        y {@code totalOut}, en positivo; el saldo de arranque negativo es salida
     * @param count          las líneas del período
     */
    public record Totals(BigDecimal openingBalance, BigDecimal totalIn, BigDecimal totalOut, long count) {
    }

    public Totals totals(Integer account, LocalDate from, LocalDate to) {
        return jdbc.queryForObject(LINES + """
                SELECT coalesce(sum(signed) FILTER (WHERE line_date < :from), 0) AS opening,
                       coalesce(sum(signed) FILTER (WHERE line_date >= :from AND signed > 0), 0) AS total_in,
                       coalesce(-sum(signed) FILTER (WHERE line_date >= :from AND signed < 0), 0) AS total_out,
                       count(*) FILTER (WHERE line_date >= :from) AS lines
                FROM lines
                """, params(account, from, to),
                (rs, row) -> new Totals(money(rs.getBigDecimal("opening")), money(rs.getBigDecimal("total_in")),
                        money(rs.getBigDecimal("total_out")), rs.getLong("lines")));
    }

    /**
     * La página pedida. El saldo se acumula desde la primera línea de la cuenta, así
     * que el de cualquier página es el mismo que con todas las líneas juntas.
     */
    public List<StatementLine> lines(Integer account, LocalDate from, LocalDate to, int page, int size) {
        MapSqlParameterSource params = params(account, from, to)
                .addValue("limit", size)
                .addValue("offset", (long) page * size);
        return lines(params, " LIMIT :limit OFFSET :offset");
    }

    /** Todas las líneas del período, en el mismo orden que las páginas (US-110). */
    public List<StatementLine> allLines(Integer account, LocalDate from, LocalDate to) {
        return lines(params(account, from, to), "");
    }

    private List<StatementLine> lines(MapSqlParameterSource params, String limit) {
        return jdbc.query(LINES + """
                , ledger AS (
                    SELECT lines.*,
                           sum(signed) OVER (ORDER BY %1$s ROWS UNBOUNDED PRECEDING) AS balance
                    FROM lines
                )
                SELECT l.line_date, l.signed, l.balance, l.reference,
                       CASE l.source_type
                           WHEN 'OPENING' THEN 'Saldo de arranque'
                           WHEN 'PAYMENT' THEN 'Cobro a socios'
                           WHEN 'TRANSACTION' THEN l.description
                           ELSE coalesce(nullif(btrim(l.description), ''), 'Transferencia')
                       END AS detail,
                       cp.id AS counterpart_id, cp.name AS counterpart_name
                FROM ledger l
                LEFT JOIN account_transfers tr ON l.source_type LIKE 'TRANSFER%%' AND tr.id = l.source_id
                LEFT JOIN financial_accounts cp ON cp.id = CASE l.source_type
                    WHEN 'TRANSFER_OUT' THEN tr.to_financial_account_id
                    WHEN 'TRANSFER_IN' THEN tr.from_financial_account_id END
                WHERE l.line_date >= :from
                ORDER BY %1$s
                """.formatted(ORDER) + limit, params,
                (rs, row) -> {
                    BigDecimal signed = money(rs.getBigDecimal("signed"));
                    Integer counterpart = rs.getObject("counterpart_id", Integer.class);
                    return new StatementLine(
                            rs.getObject("line_date", LocalDate.class),
                            rs.getString("detail"),
                            rs.getString("reference"),
                            counterpart == null ? null
                                    : new CounterpartAccount(counterpart, rs.getString("counterpart_name")),
                            signed.signum() > 0 ? signed : null,
                            signed.signum() < 0 ? signed.negate() : null,
                            money(rs.getBigDecimal("balance")));
                });
    }

    private static MapSqlParameterSource params(Integer account, LocalDate from, LocalDate to) {
        return new MapSqlParameterSource("account", account)
                .addValue("from", from)
                .addValue("to", to);
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }
}
