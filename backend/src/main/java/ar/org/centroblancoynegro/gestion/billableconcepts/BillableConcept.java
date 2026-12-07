package ar.org.centroblancoynegro.gestion.billableconcepts;

import ar.org.centroblancoynegro.gestion.accounts.Account;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroup;
import ar.org.centroblancoynegro.gestion.membercategories.MemberCategory;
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
 * Algo que se puede cobrar.
 *
 * <p>El tipo, el grupo y la categoría no cambian después del alta. Los cargos
 * ya emitidos guardan su propia descripción, importe y cuenta, así que editar
 * o desactivar el concepto no los cambia. No se borra: se desactiva.
 */
@Entity
@Table(name = "billable_concepts")
public class BillableConcept {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "charge_type", nullable = false, updatable = false)
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    private ChargeType chargeType;

    /** Solo los esporádicos. */
    @Column(name = "code", length = 30)
    private String code;

    /** El nombre en los esporádicos; en los demás, el agregado. Solo el por defecto puede no tenerlo. */
    @Column(name = "name", length = 80)
    private String name;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "discipline_group_id", updatable = false)
    private DisciplineGroup disciplineGroup;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_category_id", updatable = false)
    private MemberCategory memberCategory;

    /** Solo los esporádicos: los demás usan la del grupo o la de la categoría. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "income_account_id")
    private Account incomeAccount;

    @Column(name = "is_default", nullable = false)
    private boolean defaultConcept;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected BillableConcept() {
    }

    private BillableConcept(ChargeType chargeType, String name, DisciplineGroup disciplineGroup,
                            MemberCategory memberCategory) {
        this.chargeType = chargeType;
        this.name = name;
        this.disciplineGroup = disciplineGroup;
        this.memberCategory = memberCategory;
        this.active = true;
    }

    /** Esporádico nuevo, activo. */
    public static BillableConcept other(String name, String code, Account incomeAccount) {
        BillableConcept concept = new BillableConcept(ChargeType.OTHER, name, null, null);
        concept.code = code;
        concept.incomeAccount = incomeAccount;
        return concept;
    }

    /**
     * Concepto adicional de un grupo, activo y sin marcar por defecto.
     *
     * @param category {@code null} si no es la tarifa de una categoría
     */
    public static BillableConcept activity(String name, DisciplineGroup group, MemberCategory category) {
        return new BillableConcept(ChargeType.ACTIVITY, name, group, category);
    }

    /** Concepto adicional de una categoría, activo y sin marcar por defecto. */
    public static BillableConcept membership(String name, MemberCategory category) {
        return new BillableConcept(ChargeType.MEMBERSHIP, name, null, category);
    }

    public void updateOther(String name, String code, Account incomeAccount) {
        this.name = name;
        this.code = code;
        this.incomeAccount = incomeAccount;
    }

    public void rename(String name) {
        this.name = name;
    }

    public void markDefault() {
        this.defaultConcept = true;
    }

    /** @param name su agregado desde ahora: sin ser el por defecto, es obligatorio */
    public void unmarkDefault(String name) {
        this.defaultConcept = false;
        this.name = name;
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

    public ChargeType getChargeType() {
        return chargeType;
    }

    public String getName() {
        return name;
    }

    public DisciplineGroup getDisciplineGroup() {
        return disciplineGroup;
    }

    public MemberCategory getMemberCategory() {
        return memberCategory;
    }

    public boolean isDefaultConcept() {
        return defaultConcept;
    }

    public boolean isActive() {
        return active;
    }
}
