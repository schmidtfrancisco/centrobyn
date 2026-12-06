package ar.org.centroblancoynegro.gestion.disciplines;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;

/**
 * Disciplina del club: agrupa a los grupos para los informes y sugiere el
 * precio y la cuenta de ingresos al crear uno.
 *
 * <p>Los valores sugeridos se copian al grupo cuando se crea, así que
 * cambiarlos acá no toca a los grupos que ya existen. No se borra: se desactiva.
 */
@Entity
@Table(name = "disciplines")
public class Discipline {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "code", length = 20)
    private String code;

    @Column(name = "name", nullable = false, length = 60)
    private String name;

    @Column(name = "description")
    private String description;

    /** Clave {@code familia:nombre}, una de {@link DisciplineIcons}. */
    @Column(name = "icon", nullable = false, length = 40)
    private String icon;

    /** {@code #RRGGBB}. */
    @Column(name = "color_hex", nullable = false, length = 7)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String colorHex;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** {@code null}: no hay sugerencia. Cero: se sugiere gratis. */
    @Column(name = "suggested_fee_amount", precision = 12, scale = 2)
    private BigDecimal suggestedFeeAmount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "default_income_account_id")
    private Account incomeAccount;

    protected Discipline() {
    }

    /** Disciplina nueva, siempre activa. */
    public Discipline(Data data) {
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
        this.icon = data.icon();
        this.colorHex = data.colorHex();
        this.suggestedFeeAmount = data.suggestedFeeAmount();
        this.incomeAccount = data.incomeAccount();
    }

    /** Lo que se carga al crear o editar, ya validado. */
    public record Data(String code, String name, String description, String icon, String colorHex,
                       BigDecimal suggestedFeeAmount, Account incomeAccount) {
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

    public String getIcon() {
        return icon;
    }

    public String getColorHex() {
        return colorHex;
    }

    public boolean isActive() {
        return active;
    }

    public BigDecimal getSuggestedFeeAmount() {
        return suggestedFeeAmount;
    }

    public Account getIncomeAccount() {
        return incomeAccount;
    }
}
