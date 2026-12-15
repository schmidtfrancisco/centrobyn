package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.DisciplineSummary;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.GroupEnrollmentResponse;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.GroupSummary;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.MemberEnrollmentResponse;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.MemberSummary;
import ar.org.centroblancoynegro.gestion.members.MemberQueryRepository;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Las inscripciones de un socio, con su grupo y la disciplina; y las de un grupo, con su socio. */
@Repository
public class EnrollmentQueryRepository {

    /**
     * Vigente: sin fecha de baja o con una posterior a hoy (la que termina hoy
     * ya está cerrada). Primero las vigentes, después las cerradas; en cada
     * parte, la más reciente arriba.
     */
    private static final String BY_MEMBER = """
            SELECT e.id, e.enrolled_on, e.ended_on,
                   (e.ended_on IS NULL OR e.ended_on > :today) AS is_active,
                   g.id AS group_id, g.name AS group_name,
                   d.id AS discipline_id, d.name AS discipline_name, d.icon, d.color_hex
            FROM enrollments e
            JOIN discipline_groups g ON g.id = e.discipline_group_id
            JOIN disciplines d ON d.id = g.discipline_id
            WHERE e.member_id = :memberId
              AND (:includeClosed OR e.ended_on IS NULL OR e.ended_on > :today)
            ORDER BY is_active DESC, e.enrolled_on DESC, e.id DESC
            """;

    /**
     * Primero las vigentes, después las cerradas; en cada parte, por apellido y
     * nombre. Si un socio tiene varias cerradas, la más reciente arriba.
     */
    private static final String BY_GROUP = """
            SELECT e.id, e.enrolled_on, e.ended_on,
                   (e.ended_on IS NULL OR e.ended_on > :today) AS is_active,
                   m.id AS member_id, m.member_number, p.first_name, p.last_name
            FROM enrollments e
            JOIN members m ON m.id = e.member_id
            JOIN people p ON p.id = m.person_id
            WHERE e.discipline_group_id = :groupId
              AND (:includeClosed OR e.ended_on IS NULL OR e.ended_on > :today)
            ORDER BY is_active DESC, %s, m.id, e.enrolled_on DESC, e.id DESC
            """.formatted(MemberQueryRepository.BY_NAME);

    private final NamedParameterJdbcTemplate jdbc;

    public EnrollmentQueryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<MemberEnrollmentResponse> findByMember(int memberId, boolean includeClosed, LocalDate today) {
        Map<String, Object> params = Map.of(
                "memberId", memberId,
                "includeClosed", includeClosed,
                "today", Date.valueOf(today));
        return jdbc.query(BY_MEMBER, params, (rs, row) -> {
            Date endedOn = rs.getDate("ended_on");
            return new MemberEnrollmentResponse(
                    rs.getLong("id"),
                    rs.getDate("enrolled_on").toLocalDate(),
                    endedOn == null ? null : endedOn.toLocalDate(),
                    rs.getBoolean("is_active"),
                    new GroupSummary(
                            rs.getInt("group_id"),
                            rs.getString("group_name"),
                            new DisciplineSummary(
                                    rs.getInt("discipline_id"),
                                    rs.getString("discipline_name"),
                                    rs.getString("icon"),
                                    rs.getString("color_hex"))));
        });
    }

    public List<GroupEnrollmentResponse> findByGroup(int groupId, boolean includeClosed, LocalDate today) {
        Map<String, Object> params = Map.of(
                "groupId", groupId,
                "includeClosed", includeClosed,
                "today", Date.valueOf(today));
        return jdbc.query(BY_GROUP, params, (rs, row) -> {
            Date endedOn = rs.getDate("ended_on");
            return new GroupEnrollmentResponse(
                    rs.getLong("id"),
                    rs.getDate("enrolled_on").toLocalDate(),
                    endedOn == null ? null : endedOn.toLocalDate(),
                    rs.getBoolean("is_active"),
                    new MemberSummary(
                            rs.getInt("member_id"),
                            rs.getInt("member_number"),
                            rs.getString("first_name"),
                            rs.getString("last_name")));
        });
    }
}
