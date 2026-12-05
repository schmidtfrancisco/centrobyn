package ar.org.centroblancoynegro.gestion.thirdparties;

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
 * Con quién opera el club sin que sea un socio: un proveedor, quien alquila el
 * salón, un profesor que factura.
 *
 * <p>Si está vinculado a una persona, el contacto es el de la persona y los
 * campos de contacto propios quedan vacíos: nunca hay dos contactos. No se
 * borra: se desactiva.
 */
@Entity
@Table(name = "third_parties")
public class ThirdParty {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    /** Razón social: el nombre que va en la factura. */
    @Column(name = "legal_name", nullable = false, length = 120)
    private String legalName;

    /** CUIT, solo los 11 dígitos. */
    @Column(name = "tax_id", length = 20)
    private String taxId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "person_id")
    private Person person;

    @Column(name = "email", length = 120)
    private String email;

    @Column(name = "phone", length = 30)
    private String phone;

    @Column(name = "address", length = 150)
    private String address;

    @Column(name = "notes")
    private String notes;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected ThirdParty() {
    }

    /** Tercero nuevo, siempre activo. */
    public ThirdParty(Data data) {
        this.active = true;
        update(data);
    }

    /** Con persona, el contacto propio se borra: se muestra el de la persona. */
    public void update(Data data) {
        this.legalName = data.legalName();
        this.taxId = data.taxId();
        this.person = data.person();
        this.notes = data.notes();
        boolean linked = data.person() != null;
        this.email = linked ? null : data.email();
        this.phone = linked ? null : data.phone();
        this.address = linked ? null : data.address();
    }

    public void deactivate() {
        this.active = false;
    }

    public void reactivate() {
        this.active = true;
    }

    /** Datos del tercero, ya limpios. Los opcionales pueden ser {@code null}. */
    public record Data(String legalName, String taxId, Person person, String email, String phone,
                       String address, String notes) {
    }

    public Integer getId() {
        return id;
    }

    public String getLegalName() {
        return legalName;
    }

    public String getTaxId() {
        return taxId;
    }

    public Person getPerson() {
        return person;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public String getAddress() {
        return address;
    }

    public String getNotes() {
        return notes;
    }

    public boolean isActive() {
        return active;
    }
}
