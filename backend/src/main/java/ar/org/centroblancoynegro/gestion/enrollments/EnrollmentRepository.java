package ar.org.centroblancoynegro.gestion.enrollments;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.Optional;

/** Lo que hace falta para inscribir: las inscripciones previas del socio en el grupo, el cupo y la escritura. */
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

    private static final RowMapper<Period> PERIOD = (rs, row) -> {
        Date endedOn = rs.getDate("ended_on");
        return new Period(rs.getDate("enrolled_on").toLocalDate(), endedOn == null ? null : endedOn.toLocalDate());
    };

    private final JdbcTemplate jdbc;

    public EnrollmentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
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

    /** @param endedOn {@code null} si no tiene fecha de baja */
    public record Period(LocalDate enrolledOn, LocalDate endedOn) {
    }
}
