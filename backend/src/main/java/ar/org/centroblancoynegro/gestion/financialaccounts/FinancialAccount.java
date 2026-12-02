package ar.org.centroblancoynegro.gestion.financialaccounts;

import ar.org.centroblancoynegro.gestion.accounts.Account;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Dónde está la plata del club: una caja, un banco, una billetera, la cartera
 * de cheques o la cobranza a rendir de un cobrador.
 *
 * <p>No guarda saldo: se calcula con sus movimientos. No se borra: se desactiva.
 */
@Entity
@Table(name = "financial_accounts")
public class FinancialAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "code", length = 20)
    private String code;

    @Column(name = "name", nullable = false, length = 60)
    private String name;

    @Column(name = "account_type", nullable = false)
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    private FinancialAccountType accountType;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** Cuenta del plan que la clasifica. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private Account account;

    protected FinancialAccount() {
    }

    /** Cuenta nueva, siempre activa. */
    public FinancialAccount(String name, String code, FinancialAccountType accountType, Account account) {
        this.name = name;
        this.code = code;
        this.accountType = accountType;
        this.account = account;
        this.active = true;
    }

    public void update(String name, String code, FinancialAccountType accountType, Account account) {
        this.name = name;
        this.code = code;
        this.accountType = accountType;
        this.account = account;
    }

    public void deactivate() {
        this.active = false;
    }

    public void reactivate() {
        this.active = true;
    }

    public Integer getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public FinancialAccountType getAccountType() {
        return accountType;
    }

    public boolean isActive() {
        return active;
    }

    public Account getAccount() {
        return account;
    }
}
