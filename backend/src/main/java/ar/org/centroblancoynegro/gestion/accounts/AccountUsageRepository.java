package ar.org.centroblancoynegro.gestion.accounts;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Dónde se usa una cuenta fuera del plan. Lo consulta la baja física: las
 * foráneas ya la impedirían, pero así el mensaje dice por qué.
 *
 * <p>Se cuentan todos los registros, activos, anulados o inactivos: cualquiera
 * de ellos tiene la foránea.
 */
@Repository
public class AccountUsageRepository {

    /** Configuración que puede tener asignada una cuenta, en el orden en que se informa. */
    private static final Map<String, String> CONFIGURATION = new LinkedHashMap<>();

    static {
        CONFIGURATION.put("BILLABLE_CONCEPT", "SELECT EXISTS (SELECT 1 FROM billable_concepts WHERE income_account_id = ?)");
        CONFIGURATION.put("MEMBER_CATEGORY", "SELECT EXISTS (SELECT 1 FROM member_categories WHERE income_account_id = ?)");
        CONFIGURATION.put("DISCIPLINE", "SELECT EXISTS (SELECT 1 FROM disciplines WHERE default_income_account_id = ?)");
        CONFIGURATION.put("DISCIPLINE_GROUP", "SELECT EXISTS (SELECT 1 FROM discipline_groups WHERE income_account_id = ?)");
        CONFIGURATION.put("FINANCIAL_ACCOUNT", "SELECT EXISTS (SELECT 1 FROM financial_accounts WHERE account_id = ?)");
        CONFIGURATION.put("PAYMENT_METHOD", "SELECT EXISTS (SELECT 1 FROM payment_methods WHERE fee_expense_account_id = ?)");
    }

    private final JdbcTemplate jdbc;

    public AccountUsageRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Algún cargo, gasto o ingreso imputado a la cuenta. */
    public boolean hasMovements(Integer accountId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM charges WHERE income_account_id = ?)
                    OR EXISTS (SELECT 1 FROM cash_transactions WHERE result_account_id = ?)
                """, Boolean.class, accountId, accountId));
    }

    /** Dónde está asignada en la configuración; vacío si en ningún lado. */
    public List<String> usedIn(Integer accountId) {
        List<String> usedIn = new ArrayList<>();
        CONFIGURATION.forEach((place, sql) -> {
            if (Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, accountId))) {
                usedIn.add(place);
            }
        });
        return usedIn;
    }
}
