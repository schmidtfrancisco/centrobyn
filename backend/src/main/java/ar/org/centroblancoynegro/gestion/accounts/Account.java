package ar.org.centroblancoynegro.gestion.accounts;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Cuenta del plan de cuentas. El árbol se arma con {@code parentId}; la madre
 * no se mapea como relación porque nunca se navega desde acá.
 *
 * <p>Número, código y madre se fijan al crearla y no cambian.
 */
@Entity
@Table(name = "accounts")
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "parent_id", updatable = false)
    private Integer parentId;

    @Column(name = "number_code", nullable = false, updatable = false, length = 20)
    private String numberCode;

    @Column(name = "code", updatable = false, length = 20)
    private String code;

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Column(name = "account_type")
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    private AccountType accountType;

    @Column(name = "is_postable", nullable = false)
    private boolean postable;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected Account() {
    }

    /** Cuenta nueva, siempre activa. */
    public Account(Integer parentId, String numberCode, String code, String name,
                   AccountType accountType, boolean postable) {
        this.parentId = parentId;
        this.numberCode = numberCode;
        this.code = code;
        this.name = name;
        this.accountType = accountType;
        this.postable = postable;
        this.active = true;
    }

    public void update(String name, AccountType accountType, boolean postable) {
        this.name = name;
        this.accountType = accountType;
        this.postable = postable;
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

    public Integer getParentId() {
        return parentId;
    }

    public String getNumberCode() {
        return numberCode;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public AccountType getAccountType() {
        return accountType;
    }

    public boolean isPostable() {
        return postable;
    }

    public boolean isActive() {
        return active;
    }
}
