package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.DisciplineReference;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.GroupReference;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.MemberSummary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Lo que hace falta para inscribir (las inscripciones previas del socio en el
 * grupo, el cupo y la escritura) y para dar de baja una inscripción.
 */
@Repository
public class EnrollmentRepository {

    private static final String ACTIVE = """
            SELECT enrolled_on, ended_on FROM enrollments
            WHERE member_id = ? AND discipline_group_id = ? AND (ended_on IS NULL OR ended_on > ?)
            ORDER BY enrolled_on DESC LIMIT 1
            """;

    private static final String CLOSED_SINCE = """
            SELECT enrolled_on, ended_on FROM enrollments
            WHERE member_id = ? AND discipline_group_id = ? AND ended_on >= ?
            ORDER BY ended_on DESC, enrolled_on DESC LIMIT 1
            """;

    /** La misma regla que la ocupación de la ficha del grupo (US-22). */
    private static final String COUNT_ACTIVE = """
            SELECT COUNT(*) FROM enrollments
            WHERE discipline_group_id = ? AND (ended_on IS NULL OR ended_on > ?)
            """;

    private static final String INSERT = """
            INSERT INTO enrollments (member_id, discipline_group_id, concept_id, enrolled_on)
            VALUES (?, ?, ?, ?) RETURNING id
            """;

    private static final String ENROLLMENT_SELECT = """
            SELECT e.id, e.enrolled_on, e.ended_on,
                   m.id AS member_id, m.member_number, p.first_name, p.last_name,
                   g.id AS group_id, g.name AS group_name,
                   d.id AS discipline_id, d.name AS discipline_name
            FROM enrollments e
            JOIN members m ON m.id = e.member_id
            JOIN people p ON p.id = m.person_id
            JOIN discipline_groups g ON g.id = e.discipline_group_id
            JOIN disciplines d ON d.id = g.discipline_id
            """;

    /** Bloquea solo la inscripción: dos bajas a la vez van de a una. */
    private static final String BY_ID_FOR_UPDATE = ENROLLMENT_SELECT + """
            WHERE e.id = ?
            FOR UPDATE OF e
            """;

    /** El orden de bloqueo es el mismo para cierres en bloque que se superponen. */
    private static final String BY_GROUP_AND_IDS_FOR_UPDATE = ENROLLMENT_SELECT + """
            WHERE e.discipline_group_id = :groupId AND e.id IN (:ids)
            ORDER BY e.id
            FOR UPDATE OF e
            """;

    private static final String END = "UPDATE enrollments SET ended_on = ? WHERE id = ?";

    private static final RowMapper<Period> PERIOD = (rs, row) -> {
        Date endedOn = rs.getDate("ended_on");
        return new Period(rs.getDate("enrolled_on").toLocalDate(), endedOn == null ? null : endedOn.toLocalDate());
    };

    private static final RowMapper<Enrollment> ENROLLMENT = (rs, row) -> new Enrollment(
            rs.getLong("id"),
            PERIOD.mapRow(rs, row),
            new MemberSummary(rs.getInt("member_id"), rs.getInt("member_number"), rs.getString("first_name"),
                    rs.getString("last_name")),
            new GroupReference(rs.getInt("group_id"), rs.getString("group_name"),
                    new DisciplineReference(rs.getInt("discipline_id"), rs.getString("discipline_name"))));

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate namedJdbc;

    public EnrollmentRepository(JdbcTemplate jdbc, NamedParameterJdbcTemplate namedJdbc) {
        this.jdbc = jdbc;
        this.namedJdbc = namedJdbc;
    }

    /** La vigente del socio en el grupo, aunque tenga la baja programada. */
    public Optional<Period> findActive(int memberId, int groupId, LocalDate today) {
        return jdbc.query(ACTIVE, PERIOD, memberId, groupId, Date.valueOf(today)).stream().findFirst();
    }

    /**
     * La que terminó ese día o después. Si hay varias, la última: la nueva tiene
     * que empezar después de ella.
     */
    public Optional<Period> findEndedOnOrAfter(int memberId, int groupId, LocalDate date) {
        return jdbc.query(CLOSED_SINCE, PERIOD, memberId, groupId, Date.valueOf(date)).stream().findFirst();
    }

    public long countActive(int groupId, LocalDate today) {
        Long count = jdbc.queryForObject(COUNT_ACTIVE, Long.class, groupId, Date.valueOf(today));
        return count == null ? 0 : count;
    }

    /** @param conceptId {@code null}: sin tarifa fija */
    public long insert(int memberId, int groupId, Integer conceptId, LocalDate enrolledOn) {
        Long id = jdbc.queryForObject(INSERT, Long.class, memberId, groupId, conceptId, Date.valueOf(enrolledOn));
        if (id == null) {
            throw new IllegalStateException("La inscripción no devolvió su id");
        }
        return id;
    }

    public Optional<Enrollment> findByIdForUpdate(long id) {
        return jdbc.query(BY_ID_FOR_UPDATE, ENROLLMENT, id).stream().findFirst();
    }

    public List<Enrollment> findGroupEnrollmentsForUpdate(int groupId, List<Long> ids) {
        return namedJdbc.query(BY_GROUP_AND_IDS_FOR_UPDATE, Map.of("groupId", groupId, "ids", ids), ENROLLMENT);
    }

    /** La baja es llenar la fecha: la fila nunca se borra, porque generó cargos. */
    public void end(long id, LocalDate endedOn) {
        jdbc.update(END, Date.valueOf(endedOn), id);
    }

    public record Enrollment(long id, Period period, MemberSummary member, GroupReference group) {
    }

    /** @param endedOn {@code null} si no tiene fecha de baja */
    public record Period(LocalDate enrolledOn, LocalDate endedOn) {
    }
}
