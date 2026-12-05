package ar.org.centroblancoynegro.gestion.users;

import ar.org.centroblancoynegro.gestion.people.PeopleDtos.MemberSummary;
import ar.org.centroblancoynegro.gestion.users.UserDtos.UserPerson;
import ar.org.centroblancoynegro.gestion.users.UserDtos.UserResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Lectura de los usuarios con su persona, si es socia y si es cobradora. El
 * estado se calcula acá con el reloj de la aplicación.
 */
@Repository
public class UserQueryRepository {

    private static final String SELECT = """
            SELECT u.id, u.email, u.is_active, u.password_hash IS NOT NULL AS has_password,
                   u.locked_until, u.last_login_at,
                   ARRAY(SELECT r.role::text FROM user_roles r WHERE r.user_id = u.id ORDER BY r.role) AS roles,
                   p.id AS person_id, p.first_name, p.last_name, p.document_type::text AS document_type,
                   p.document_number,
                   m.id AS member_id, m.member_number, m.status::text AS member_status,
                   EXISTS (SELECT 1 FROM collectors c WHERE c.person_id = p.id AND c.is_active) AS is_collector
            FROM users u
            JOIN people p ON p.id = u.person_id
            LEFT JOIN members m ON m.person_id = p.id
            """;

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public UserQueryRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Todos, activos y desactivados, por apellido y nombre. */
    public List<UserResponse> findAll() {
        Instant now = Instant.now(clock);
        return jdbc.query(SELECT + " ORDER BY p.last_name, p.first_name, u.id", (rs, row) -> map(rs, now));
    }

    public Optional<UserResponse> findById(Integer id) {
        Instant now = Instant.now(clock);
        return jdbc.query(SELECT + " WHERE u.id = ?", (rs, row) -> map(rs, now), id).stream().findFirst();
    }

    private static UserResponse map(ResultSet rs, Instant now) throws SQLException {
        Instant lockedUntil = instant(rs.getTimestamp("locked_until"));
        boolean active = rs.getBoolean("is_active");
        int memberId = rs.getInt("member_id");
        MemberSummary member = rs.wasNull() ? null
                : new MemberSummary(memberId, rs.getInt("member_number"), rs.getString("member_status"));
        UserPerson person = new UserPerson(
                rs.getInt("person_id"),
                rs.getString("first_name"),
                rs.getString("last_name"),
                rs.getString("document_type"),
                rs.getString("document_number"),
                member,
                rs.getBoolean("is_collector"));
        return new UserResponse(
                rs.getInt("id"),
                rs.getString("email"),
                roles(rs.getArray("roles")),
                UserStatus.of(active, lockedUntil, rs.getBoolean("has_password"), now),
                lockedUntil,
                instant(rs.getTimestamp("last_login_at")),
                person);
    }

    private static List<String> roles(Array array) throws SQLException {
        return array == null ? List.of() : Arrays.stream((Object[]) array.getArray()).map(String::valueOf).toList();
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
