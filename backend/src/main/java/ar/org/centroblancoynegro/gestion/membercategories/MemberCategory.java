package ar.org.centroblancoynegro.gestion.membercategories;

import ar.org.centroblancoynegro.gestion.accounts.Account;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Categoría de socio: agrupa a los socios y define su cuota societaria.
 *
 * <p>Los socios la referencian por id, así que cambiarle el nombre, el código
 * o el rango de edad no les cambia la categoría. Los cargos ya emitidos guardan
 * su propia descripción y cuenta de ingreso, así que tampoco cambian.
 * No se borra: se desactiva.
 */
@Entity
@Table(name = "member_categories")
public class MemberCategory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "code", length = 20)
    private String code;

    @Column(name = "name", nullable = false, length = 60)
    private String name;

    @Column(name = "description")
    private String description;

    /** Sin mínimo: desde cualquier edad. */
    @Column(name = "min_age")
    private Integer minAge;

    /** Sin máximo: sin tope de edad. */
    @Column(name = "max_age")
    private Integer maxAge;

    @Column(name = "charges_enrollment", nullable = false)
    private boolean chargesEnrollment;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** Opcional: si falta, la cuota se imputa a la cuenta que defina el módulo de cuotas. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "income_account_id")
    private Account incomeAccount;

    protected MemberCategory() {
    }

    /** Categoría nueva, siempre activa. */
    public MemberCategory(Data data) {
        apply(data);
        this.active = true;
    }

    public void update(Data data) {
        apply(data);
    }

    private void apply(Data data) {
        this.code = data.code();
        this.name = data.name();
        this.description = data.description();
        this.minAge = data.minAge();
        this.maxAge = data.maxAge();
        this.chargesEnrollment = data.chargesEnrollment();
        this.incomeAccount = data.incomeAccount();
    }

    /** Lo que se carga al crear o editar, ya validado. */
    public record Data(String code, String name, String description, Integer minAge, Integer maxAge,
                       boolean chargesEnrollment, Account incomeAccount) {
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

    public String getDescription() {
        return description;
    }

    public Integer getMinAge() {
        return minAge;
    }

    public Integer getMaxAge() {
        return maxAge;
    }

    public boolean isChargesEnrollment() {
        return chargesEnrollment;
    }

    public boolean isActive() {
        return active;
    }

    public Account getIncomeAccount() {
        return incomeAccount;
    }
}
