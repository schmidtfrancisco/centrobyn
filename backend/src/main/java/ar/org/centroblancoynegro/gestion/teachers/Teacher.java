package ar.org.centroblancoynegro.gestion.teachers;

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

import java.time.LocalDate;

/**
 * Profesor: un rol sobre la persona, como socio. La tabla es flaca a propósito:
 * casi todo lo del profesor es de la persona. Una persona es profesor una sola
 * vez. No se borra: se desactiva y se reactiva.
 */
@Entity
@Table(name = "teachers")
public class Teacher {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "person_id", nullable = false, updatable = false)
    private Person person;

    /** Desde cuándo dicta en el club; {@code null} si no se sabe. */
    @Column(name = "hired_on")
    private LocalDate hiredOn;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(name = "notes")
    private String notes;

    protected Teacher() {
    }

    /** Profesor nuevo, activo. */
    public Teacher(Person person, LocalDate hiredOn, String notes) {
        this.person = person;
        this.hiredOn = hiredOn;
        this.notes = notes;
        this.active = true;
    }

    public void update(LocalDate hiredOn, String notes) {
        this.hiredOn = hiredOn;
        this.notes = notes;
    }

    /** Las asignaciones a grupos no se tocan: ni al desactivar ni al reactivar. */
    public void setActive(boolean active) {
        this.active = active;
    }

    public Integer getId() {
        return id;
    }

    public Person getPerson() {
        return person;
    }

    public LocalDate getHiredOn() {
        return hiredOn;
    }

    public boolean isActive() {
        return active;
    }

    public String getNotes() {
        return notes;
    }
}
