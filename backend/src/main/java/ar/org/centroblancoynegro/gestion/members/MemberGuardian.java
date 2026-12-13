package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.people.Person;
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
 * Adulto responsable de un socio menor: a quién llamar, a quién reclamarle la
 * deuda y quién puede ver el carnet. La fila se conserva cuando el socio cumple 18.
 */
@Entity
@Table(name = "member_guardians")
public class MemberGuardian {

    public static final int RELATIONSHIP_MAX = 30;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false, updatable = false)
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "guardian_person_id", nullable = false, updatable = false)
    private Person guardian;

    /** Texto libre a propósito: el código no ramifica según su valor. */
    @Column(name = "relationship", length = RELATIONSHIP_MAX)
    private String relationship;

    @Column(name = "is_primary", nullable = false)
    private boolean primary;

    protected MemberGuardian() {
    }

    /** El responsable que se carga en el alta, siempre el principal. */
    public static MemberGuardian primary(Member member, Person guardian, String relationship) {
        MemberGuardian link = new MemberGuardian();
        link.member = member;
        link.guardian = guardian;
        link.relationship = relationship;
        link.primary = true;
        return link;
    }

    /** Un responsable vinculado después del alta (US-9). */
    public static MemberGuardian link(Member member, Person guardian, String relationship, boolean primary) {
        MemberGuardian link = new MemberGuardian();
        link.member = member;
        link.guardian = guardian;
        link.relationship = relationship;
        link.primary = primary;
        return link;
    }

    public void setRelationship(String relationship) {
        this.relationship = relationship;
    }

    /** Hay un solo primario por socio: antes de marcar a uno, se desmarca al otro y se guarda. */
    public void setPrimary(boolean primary) {
        this.primary = primary;
    }

    public Integer getId() {
        return id;
    }

    public Member getMember() {
        return member;
    }

    public Person getGuardian() {
        return guardian;
    }

    public String getRelationship() {
        return relationship;
    }

    public boolean isPrimary() {
        return primary;
    }
}
