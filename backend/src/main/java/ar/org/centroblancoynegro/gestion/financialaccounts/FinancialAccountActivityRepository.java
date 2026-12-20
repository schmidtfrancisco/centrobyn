package ar.org.centroblancoynegro.gestion.financialaccounts;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementSetter;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Lo que pasó en las cuentas financieras: saldo, movimientos y cobrador
 * asignado. Todo se calcula con el saldo de arranque y las tablas de
 * movimientos; nada se guarda.
 *
 * <p>Cada consulta recibe un conjunto de cuentas, para que el listado haga
 * una sola consulta y la validación de una cuenta use exactamente el mismo
 * cálculo.
 */
@Repository
public class FinancialAccountActivityRepository {

    /**
     * Saldo = saldo de arranque (si su fecha ya llegó) + pagos activos +
     * ingresos varios activos + transferencias activas que entran − gastos
     * activos − transferencias activas que salen. Los anulados no cuentan.
     */
    private static final String BALANCES = """
            SELECT fa.id,
                   CASE WHEN fa.opening_date <= ? THEN fa.opening_balance ELSE 0 END
                 + COALESCE((SELECT SUM(p.total_amount) FROM payments p
                             WHERE p.financial_account_id = fa.id AND p.status = 'ACTIVE'), 0)
                 + COALESCE((SELECT SUM(CASE t.direction WHEN 'INCOME' THEN t.total_amount
                                                         ELSE -t.total_amount END)
                             FROM cash_transactions t
                             WHERE t.financial_account_id = fa.id AND t.status = 'ACTIVE'), 0)
                 + COALESCE((SELECT SUM(tr.amount) FROM account_transfers tr
                             WHERE tr.to_financial_account_id = fa.id AND tr.status = 'ACTIVE'), 0)
                 - COALESCE((SELECT SUM(tr.amount) FROM account_transfers tr
                             WHERE tr.from_financial_account_id = fa.id AND tr.status = 'ACTIVE'), 0)
                   AS balance
            FROM financial_accounts fa
            WHERE fa.id = ANY (?)
            """;

    /** Cualquier movimiento, activo o anulado. */
    private static final String WITH_MOVEMENTS = """
            SELECT fa.id
            FROM financial_accounts fa
            WHERE fa.id = ANY (?)
              AND (EXISTS (SELECT 1 FROM payments p WHERE p.financial_account_id = fa.id)
                OR EXISTS (SELECT 1 FROM cash_transactions t WHERE t.financial_account_id = fa.id)
                OR EXISTS (SELECT 1 FROM account_transfers tr
                           WHERE tr.from_financial_account_id = fa.id
                              OR tr.to_financial_account_id = fa.id))
            """;

    /** Dos cobradores activos nunca comparten cuenta (índice único parcial). */
    private static final String ACTIVE_COLLECTORS = """
            SELECT c.financial_account_id, c.id, p.first_name, p.last_name
            FROM collectors c
            JOIN people p ON p.id = c.person_id
            WHERE c.is_active AND c.financial_account_id = ANY (?)
            """;

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public FinancialAccountActivityRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /**
     * Saldo de cada cuenta, con dos decimales. Es el único cálculo de saldo:
     * lo usan el listado y la validación de desactivar.
     */
    public Map<Integer, BigDecimal> balances(Collection<Integer> financialAccountIds) {
        Map<Integer, BigDecimal> balances = new HashMap<>();
        if (financialAccountIds.isEmpty()) {
            return balances;
        }
        LocalDate today = LocalDate.now(clock);
        jdbc.query(BALANCES, ps -> {
            ps.setObject(1, today);
            ps.setArray(2, ps.getConnection().createArrayOf("integer", financialAccountIds.toArray()));
        }, rs -> {
            balances.put(rs.getInt("id"), rs.getBigDecimal("balance").setScale(2, RoundingMode.UNNECESSARY));
        });
        return balances;
    }

    public BigDecimal balance(Integer financialAccountId) {
        return balances(Set.of(financialAccountId)).getOrDefault(financialAccountId, BigDecimal.ZERO.setScale(2));
    }

    /** Las cuentas que tienen algún movimiento, anulado o no. */
    public Set<Integer> withMovements(Collection<Integer> financialAccountIds) {
        Set<Integer> result = new HashSet<>();
        if (financialAccountIds.isEmpty()) {
            return result;
        }
        jdbc.query(WITH_MOVEMENTS, ids(financialAccountIds), rs -> {
            result.add(rs.getInt("id"));
        });
        return result;
    }

    public boolean hasMovements(Integer financialAccountId) {
        return !withMovements(Set.of(financialAccountId)).isEmpty();
    }

    /** El cobrador activo de cada cuenta que tiene uno. */
    public Map<Integer, Collector> activeCollectors(Collection<Integer> financialAccountIds) {
        Map<Integer, Collector> result = new HashMap<>();
        if (financialAccountIds.isEmpty()) {
            return result;
        }
        jdbc.query(ACTIVE_COLLECTORS, ids(financialAccountIds), rs -> {
            result.put(rs.getInt("financial_account_id"),
                    new Collector(rs.getInt("id"), rs.getString("first_name"), rs.getString("last_name")));
        });
        return result;
    }

    public Collector activeCollector(Integer financialAccountId) {
        return activeCollectors(Set.of(financialAccountId)).get(financialAccountId);
    }

    private static PreparedStatementSetter ids(Collection<Integer> ids) {
        return ps -> ps.setArray(1, ps.getConnection().createArrayOf("integer", ids.toArray()));
    }

    /** Cobrador activo asignado a una cuenta. */
    public record Collector(Integer id, String firstName, String lastName) {
    }
}
