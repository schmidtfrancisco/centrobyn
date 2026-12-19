package ar.org.centroblancoynegro.gestion.collections;

import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.CollectedCharge;
import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.CollectedMember;
import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.CollectedPeriod;
import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.DisciplineReference;
import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.GroupTeacher;
import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.TeacherGroup;
import ar.org.centroblancoynegro.gestion.members.MemberQueryRepository;
import ar.org.centroblancoynegro.gestion.teachers.TeacherRole;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Los cobros de los grupos y quién da cada uno (US-103). Solo lectura. */
@Repository
public class CollectionRepository {

    /**
     * Cada fila es un cargo, no un recibo: un recibo mezcla actividades. El grupo
     * sale de la inscripción, así entran todas las tarifas del grupo.
     */
    private static final String SELECT_CHARGES = """
            SELECT e.discipline_group_id AS group_id, c.id, py.paid_on, c.amount, bp.year, bp.month,
                   m.id AS member_id, p.first_name, p.last_name
            FROM charges c
            JOIN payments py ON py.id = c.payment_id
            JOIN enrollments e ON e.id = c.enrollment_id
            JOIN billing_periods bp ON bp.id = c.billing_period_id
            JOIN members m ON m.id = c.member_id
            JOIN people p ON p.id = m.person_id
            WHERE e.discipline_group_id IN (:groupIds)
              AND c.charge_type = 'ACTIVITY' AND c.status = 'PAID'
              AND py.status = 'ACTIVE' AND py.paid_on >= :from AND py.paid_on < :until
            ORDER BY py.paid_on, %s, m.id, bp.year, bp.month, c.id
            """.formatted(MemberQueryRepository.BY_NAME);

    /** Primero donde es titular; dentro de cada rol, por disciplina y nombre del grupo. */
    private static final String SELECT_TEACHER_GROUPS = """
            SELECT g.id, g.name, gt.role::text AS role, d.id AS discipline_id, d.name AS discipline_name
            FROM group_teachers gt
            JOIN discipline_groups g ON g.id = gt.discipline_group_id
            JOIN disciplines d ON d.id = g.discipline_id
            WHERE gt.teacher_id = :teacherId
            ORDER BY gt.role, %s, d.id, %s, g.id
            """.formatted(MemberQueryRepository.NORMALIZE.formatted("d.name"),
                    MemberQueryRepository.NORMALIZE.formatted("g.name"));

    /** El titular y después los ayudantes, por apellido y nombre. */
    private static final String SELECT_GROUP_TEACHERS = """
            SELECT t.id, p.first_name, p.last_name, gt.role::text AS role
            FROM group_teachers gt
            JOIN teachers t ON t.id = gt.teacher_id
            JOIN people p ON p.id = t.person_id
            WHERE gt.discipline_group_id = :groupId
            ORDER BY gt.role, %s, t.id
            """.formatted(MemberQueryRepository.BY_NAME);

    private final NamedParameterJdbcTemplate jdbc;

    public CollectionRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Lo cobrado en el mes en cada grupo, en el orden del listado; el que no tuvo cobros no está. */
    public Map<Integer, List<CollectedCharge>> findCharges(Collection<Integer> groupIds, YearMonth month) {
        Map<Integer, List<CollectedCharge>> charges = new HashMap<>();
        if (groupIds.isEmpty()) {
            return charges;
        }
        MapSqlParameterSource params = new MapSqlParameterSource("groupIds", groupIds)
                .addValue("from", month.atDay(1))
                .addValue("until", month.plusMonths(1).atDay(1));
        jdbc.query(SELECT_CHARGES, params, rs -> {
            charges.computeIfAbsent(rs.getInt("group_id"), id -> new ArrayList<>()).add(new CollectedCharge(
                    rs.getLong("id"),
                    rs.getObject("paid_on", LocalDate.class),
                    rs.getBigDecimal("amount"),
                    new CollectedPeriod(rs.getInt("year"), rs.getInt("month")),
                    new CollectedMember(rs.getInt("member_id"), rs.getString("first_name"),
                            rs.getString("last_name"))));
        });
        return charges;
    }

    /** Los que da hoy, como titular o como ayudante. */
    public List<TeacherGroup> findTeacherGroups(Integer teacherId) {
        return jdbc.query(SELECT_TEACHER_GROUPS, new MapSqlParameterSource("teacherId", teacherId),
                (rs, row) -> new TeacherGroup(rs.getInt("id"), rs.getString("name"),
                        new DisciplineReference(rs.getInt("discipline_id"), rs.getString("discipline_name")),
                        TeacherRole.valueOf(rs.getString("role"))));
    }

    /** Los que dan el grupo hoy. */
    public List<GroupTeacher> findGroupTeachers(Integer groupId) {
        return jdbc.query(SELECT_GROUP_TEACHERS, new MapSqlParameterSource("groupId", groupId),
                (rs, row) -> new GroupTeacher(rs.getInt("id"), rs.getString("first_name"),
                        rs.getString("last_name"), TeacherRole.valueOf(rs.getString("role"))));
    }
}
