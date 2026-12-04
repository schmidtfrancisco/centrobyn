package ar.org.centroblancoynegro.gestion.familygroups;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Grupo familiar: socios que se pueden cobrar juntos. No tiene titular y el
 * nombre se puede repetir (dos "Familia Sánchez" son dos familias distintas).
 */
@Entity
@Table(name = "family_groups")
public class FamilyGroup {

    public static final int NAME_MAX = 80;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "name", nullable = false, length = NAME_MAX)
    private String name;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected FamilyGroup() {
    }

    /** Grupo nuevo, siempre activo. */
    public FamilyGroup(String name) {
        this.name = name;
        this.active = true;
    }

    public Integer getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public boolean isActive() {
        return active;
    }
}
