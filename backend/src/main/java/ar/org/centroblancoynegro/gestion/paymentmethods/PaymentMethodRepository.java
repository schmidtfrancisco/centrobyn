package ar.org.centroblancoynegro.gestion.paymentmethods;

import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Los medios de pago ({@code payment_methods}). Solo lectura: administrarlos es de otra historia. */
@Repository
public class PaymentMethodRepository {

    private static final String SELECT = """
            SELECT id, code, name, is_active, financial_account_type::text AS account_type
            FROM payment_methods
            """;

    private static final RowMapper<PaymentMethodResponse> METHOD = (rs, row) -> {
        String accountType = rs.getString("account_type");
        return new PaymentMethodResponse(
                rs.getInt("id"),
                rs.getString("code"),
                rs.getString("name"),
                rs.getBoolean("is_active"),
                accountType == null ? null : FinancialAccountType.valueOf(accountType));
    };

    private final JdbcTemplate jdbc;

    public PaymentMethodRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Activos e inactivos, en el orden en que se cargaron. */
    public List<PaymentMethodResponse> findAll() {
        return jdbc.query(SELECT + " ORDER BY id", METHOD);
    }

    /** Como va a seguir hasta el final de la transacción: mientras dura, nadie lo desactiva. */
    public Optional<PaymentMethodResponse> findByIdForShare(int id) {
        return jdbc.query(SELECT + " WHERE id = ? FOR SHARE", METHOD, id).stream().findFirst();
    }
}
