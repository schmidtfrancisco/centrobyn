package ar.org.centroblancoynegro.gestion.users;

import ar.org.centroblancoynegro.gestion.people.Person;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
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

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

/**
 * Usuario del sistema: un rol sobre una persona. El correo es la credencial.
 *
 * <p>No tiene baja física: se desactiva. Los pagos, gastos y anulaciones guardan
 * quién los hizo apuntando a esta tabla.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "person_id", nullable = false)
    private Person person;

    @Column(name = "email", nullable = false, length = 120)
    private String email;

    /** {@code {bcrypt}} + hash. {@code null} = la cuenta todavía no se activó. */
    @Column(name = "password_hash", length = 120)
    private String passwordHash;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    /** Hash del token del enlace para definir la contraseña; el token en sí solo viaja en el correo. */
    @Column(name = "password_token", length = 100)
    private String passwordToken;

    @Column(name = "password_token_expires")
    private Instant passwordTokenExpires;

    @Column(name = "failed_login_attempts", nullable = false)
    private short failedLoginAttempts;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role", nullable = false)
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    private Set<UserRole> roles = EnumSet.noneOf(UserRole.class);

    protected User() {
    }

    /** Usuario nuevo, activo y sin contraseña: la define desde el enlace de invitación. */
    public User(Person person, String email, Set<UserRole> roles) {
        this.person = person;
        this.email = email;
        this.active = true;
        this.roles = EnumSet.copyOf(roles);
    }

    /** Cambiar el correo anula el enlace pendiente: llegó a la dirección anterior. */
    public void changeEmail(String newEmail) {
        if (!newEmail.equals(email)) {
            email = newEmail;
            clearPasswordToken();
        }
    }

    /** @return si los roles cambiaron */
    public boolean replaceRoles(Set<UserRole> newRoles) {
        if (roles.equals(newRoles)) {
            return false;
        }
        roles.retainAll(newRoles);
        roles.addAll(newRoles);
        return true;
    }

    public void deactivate() {
        active = false;
    }

    /** Vuelve con la contraseña que tenía; si nunca la definió, sigue sin activar. */
    public void reactivate() {
        active = true;
    }

    public void unlock() {
        failedLoginAttempts = 0;
        lockedUntil = null;
    }

    /** Reemplaza el hash del token: el enlace anterior deja de servir. La contraseña no se toca. */
    public void issuePasswordToken(String tokenHash, Instant expires) {
        passwordToken = tokenHash;
        passwordTokenExpires = expires;
    }

    private void clearPasswordToken() {
        passwordToken = null;
        passwordTokenExpires = null;
    }

    public Integer getId() {
        return id;
    }

    public Person getPerson() {
        return person;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public boolean hasPassword() {
        return passwordHash != null;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public String getPasswordToken() {
        return passwordToken;
    }

    public Instant getPasswordTokenExpires() {
        return passwordTokenExpires;
    }

    public short getFailedLoginAttempts() {
        return failedLoginAttempts;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public Set<UserRole> getRoles() {
        return roles;
    }
}
