package ar.org.centroblancoynegro.gestion.disciplinegroups;

import ar.org.centroblancoynegro.gestion.accounts.Account;
import ar.org.centroblancoynegro.gestion.disciplines.Discipline;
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
 * Grupo de una disciplina: es donde se inscriben los socios y lo que se cobra.
 *
 * <p>Su cuenta de ingresos es la que se copia a los cargos; la de la disciplina
 * solo se sugiere al crearlo. Los cargos ya emitidos guardan su propia
 * descripción y cuenta, así que editar el grupo no los cambia. La disciplina no
 * se cambia después del alta. No se borra: se desactiva.
 */
@Entity
@Table(name = "discipline_groups")
public class DisciplineGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "discipline_id", nullable = false, updatable = false)
    private Discipline discipline;

    @Column(name = "name", nullable = false, length = 60)
    private String name;

    @Column(name = "min_age")
    @JdbcTypeCode(SqlTypes.SMALLINT)
    private Integer minAge;

    @Column(name = "max_age")
    @JdbcTypeCode(SqlTypes.SMALLINT)
    private Integer maxAge;

    /** {@code null}: sin definir. */
    @Column(name = "gender")
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    private GroupGender gender;

    /** {@code null}: sin límite. Nunca cero. */
    @Column(name = "capacity")
    @JdbcTypeCode(SqlTypes.SMALLINT)
    private Integer capacity;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "income_account_id")
    private Account incomeAccount;

    protected DisciplineGroup() {
    }

    /** Grupo nuevo, siempre activo. */
    public DisciplineGroup(Discipline discipline, Data data) {
        this.discipline = discipline;
        this.active = true;
        apply(data);
    }

    public void update(Data data) {
        apply(data);
    }

    public void deactivate() {
        active = false;
    }

    public void reactivate() {
        active = true;
    }

    private void apply(Data data) {
        this.name = data.name();
        this.minAge = data.minAge();
        this.maxAge = data.maxAge();
        this.gender = data.gender();
        this.capacity = data.capacity();
        this.incomeAccount = data.incomeAccount();
    }

    /** Lo que se carga al crear y también se puede editar, ya validado. */
    public record Data(String name, Integer minAge, Integer maxAge, GroupGender gender, Integer capacity,
                       Account incomeAccount) {
    }

    public Integer getId() {
        return id;
    }

    public Discipline getDiscipline() {
        return discipline;
    }

    public String getName() {
        return name;
    }

    /** {@code null}: sin mínimo. */
    public Integer getMinAge() {
        return minAge;
    }

    /** {@code null}: sin máximo. */
    public Integer getMaxAge() {
        return maxAge;
    }

    /** {@code null}: sin límite. */
    public Integer getCapacity() {
        return capacity;
    }

    public boolean isActive() {
        return active;
    }
}
