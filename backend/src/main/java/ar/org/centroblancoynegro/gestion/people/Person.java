package ar.org.centroblancoynegro.gestion.people;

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

import java.time.LocalDate;

/**
 * Persona: cualquier ser humano que el club necesita nombrar. Los roles (socio,
 * profesor, usuario, tercero) cuelgan de ella. No tiene baja: se da de baja el rol.
 *
 * <p>El documento, la fecha de nacimiento y los datos de contacto son opcionales
 * a nivel persona (un responsable o un tercero pueden no tenerlos); cada rol
 * exige los suyos.
 */
@Entity
@Table(name = "people")
public class Person {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "first_name", nullable = false, length = 60)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 60)
    private String lastName;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "document_type")
    private DocumentType documentType;

    @Column(name = "document_number", length = 20)
    private String documentNumber;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Column(name = "email", length = 120)
    private String email;

    @Column(name = "phone", length = 30)
    private String phone;

    @Column(name = "address", length = 150)
    private String address;

    protected Person() {
    }

    /** Persona nueva con los datos ya validados. */
    public Person(Data data) {
        this.firstName = data.firstName();
        this.lastName = data.lastName();
        this.documentType = data.documentType();
        this.documentNumber = data.documentNumber();
        this.birthDate = data.birthDate();
        this.email = data.email();
        this.phone = data.phone();
        this.address = data.address();
    }

    /**
     * Completa solo los datos que la persona no tiene; los que ya tiene no se
     * cambian. El tipo de documento acompaña al número: se completa junto con él.
     */
    public void completeWith(Data data) {
        if (documentNumber == null && data.documentNumber() != null) {
            documentType = data.documentType();
            documentNumber = data.documentNumber();
        }
        if (birthDate == null) {
            birthDate = data.birthDate();
        }
        if (email == null) {
            email = data.email();
        }
        if (phone == null) {
            phone = data.phone();
        }
        if (address == null) {
            address = data.address();
        }
    }

    /**
     * Reemplaza todos los datos por los corregidos, incluidos el nombre y el
     * documento. Como los roles cuelgan de la persona, el cambio se ve en todos.
     */
    public void correctWith(Data data) {
        this.firstName = data.firstName();
        this.lastName = data.lastName();
        this.documentType = data.documentType();
        this.documentNumber = data.documentNumber();
        this.birthDate = data.birthDate();
        this.email = data.email();
        this.phone = data.phone();
        this.address = data.address();
    }

    /** Datos personales, ya limpios. Los opcionales pueden ser {@code null}. */
    public record Data(String firstName, String lastName, DocumentType documentType, String documentNumber,
                       LocalDate birthDate, String email, String phone, String address) {
    }

    public Integer getId() {
        return id;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public DocumentType getDocumentType() {
        return documentType;
    }

    public String getDocumentNumber() {
        return documentNumber;
    }

    public LocalDate getBirthDate() {
        return birthDate;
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
}
