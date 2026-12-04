package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.familygroups.FamilyGroup;
import ar.org.centroblancoynegro.gestion.membercategories.MemberCategory;
import ar.org.centroblancoynegro.gestion.people.Person;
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

import java.time.LocalDate;

/**
 * Socio: el rol de socio sobre una persona. No repite datos personales.
 * El número de socio es su identidad pública; no se reutiliza.
 */
@Entity
@Table(name = "members")
public class Member {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "person_id", nullable = false, updatable = false)
    private Person person;

    @Column(name = "member_number", nullable = false)
    private Integer memberNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_category_id", nullable = false)
    private MemberCategory category;

    /** {@code true} = no reclasificar por edad (el check de US-14, negado). */
    @Column(name = "category_overridden", nullable = false)
    private boolean categoryOverridden;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "status", nullable = false)
    private MemberStatus status;

    @Column(name = "joined_on", nullable = false)
    private LocalDate joinedOn;

    @Column(name = "left_on")
    private LocalDate leftOn;

    /** {@code null} = socio suelto. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "family_group_id")
    private FamilyGroup familyGroup;

    protected Member() {
    }

    /**
     * Alta: nace activo, sin fecha de baja y con la reclasificación automática
     * por edad habilitada. El historial de estados y categorías arranca con el
     * primer cambio, no con el alta.
     */
    public Member(Person person, Integer memberNumber, MemberCategory category, LocalDate joinedOn,
                  FamilyGroup familyGroup) {
        this.person = person;
        this.memberNumber = memberNumber;
        this.category = category;
        this.categoryOverridden = false;
        this.status = MemberStatus.ACTIVE;
        this.joinedOn = joinedOn;
        this.familyGroup = familyGroup;
    }

    public Integer getId() {
        return id;
    }

    public Person getPerson() {
        return person;
    }

    public Integer getMemberNumber() {
        return memberNumber;
    }

    public MemberCategory getCategory() {
        return category;
    }

    public boolean isCategoryOverridden() {
        return categoryOverridden;
    }

    public MemberStatus getStatus() {
        return status;
    }

    public LocalDate getJoinedOn() {
        return joinedOn;
    }

    public LocalDate getLeftOn() {
        return leftOn;
    }

    public FamilyGroup getFamilyGroup() {
        return familyGroup;
    }
}
