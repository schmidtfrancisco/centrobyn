package ar.org.centroblancoynegro.gestion.disciplinegroups;

import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.AccountSummary;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.DisciplineGroupListItem;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.DisciplineGroupResponse;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.DisciplineReference;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.DisciplineSummary;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupDtos.TeacherSummary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Lecturas de los grupos: el listado, con profesor principal y ocupación, y los datos de uno. */
@Repository
public class DisciplineGroupQueryRepository {

    private static final String NORMALIZE = "translate(lower(%s), 'áéíóúüñàèìòù', 'aeiouunaeiou')";

    /** Una inscripción que termina hoy ya no ocupa lugar. */
    private static final String SELECT = """
            SELECT g.id, g.name, g.min_age, g.max_age, g.gender::text AS gender, g.capacity, g.is_active,
                   d.id AS discipline_id, d.name AS discipline_name, d.icon, d.color_hex,
                   d.is_active AS discipline_active,
                   t.id AS teacher_id, p.first_name, p.last_name,
                   e.active_enrollments
            FROM discipline_groups g
            JOIN disciplines d ON d.id = g.discipline_id
            LEFT JOIN group_teachers gt ON gt.discipline_group_id = g.id AND gt.role = 'HEAD'
            LEFT JOIN teachers t ON t.id = gt.teacher_id
            LEFT JOIN people p ON p.id = t.person_id
            CROSS JOIN LATERAL (
                SELECT COUNT(*) AS active_enrollments FROM enrollments en
                WHERE en.discipline_group_id = g.id AND (en.ended_on IS NULL OR en.ended_on > ?)) e
            WHERE TRUE
            """;

    private static final String SELECT_ONE = """
            SELECT g.id, g.name, g.min_age, g.max_age, g.gender::text AS gender, g.capacity, g.is_active,
                   d.id AS discipline_id, d.name AS discipline_name, d.is_active AS discipline_active,
                   a.id AS account_id, a.number_code, a.name AS account_name,
                   ARRAY(SELECT m.month::int FROM group_billing_months m
                         WHERE m.discipline_group_id = g.id ORDER BY m.month) AS billing_months,
                   (SELECT COUNT(*) FROM enrollments en
                    WHERE en.discipline_group_id = g.id
                      AND (en.ended_on IS NULL OR en.ended_on > ?)) AS active_enrollments
            FROM discipline_groups g
            JOIN disciplines d ON d.id = g.discipline_id
            LEFT JOIN accounts a ON a.id = g.income_account_id
            WHERE g.id = ?
            """;

    private final JdbcTemplate jdbc;

    public DisciplineGroupQueryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Los que cumplen todos los filtros, sin un orden en particular. */
    public List<DisciplineGroupListItem> find(DisciplineGroupFilter filter, LocalDate today) {
        StringBuilder sql = new StringBuilder(SELECT);
        List<Object> params = new ArrayList<>();
        params.add(today);
        if (!filter.includeInactive()) {
            sql.append(" AND g.is_active AND d.is_active");
        }
        if (filter.search() != null && !filter.search().isBlank()) {
            sql.append(" AND ").append(NORMALIZE.formatted("g.name"))
                    .append(" LIKE ").append(NORMALIZE.formatted("?"));
            params.add("%" + escapeLike(filter.search().strip().toLowerCase(Locale.ROOT)) + "%");
        }
        if (filter.disciplineId() != null) {
            sql.append(" AND g.discipline_id = ?");
            params.add(filter.disciplineId());
        }
        if (filter.gender() != null) {
            sql.append(" AND g.gender = ?::group_gender");
            params.add(filter.gender().name());
        }
        if (filter.withCapacity()) {
            sql.append(" AND (g.capacity IS NULL OR e.active_enrollments < g.capacity)");
        }
        return jdbc.query(sql.toString(), (rs, row) -> toItem(rs), params.toArray());
    }

    public Optional<DisciplineGroupResponse> findById(Integer id, LocalDate today) {
        return jdbc.query(SELECT_ONE, (rs, row) -> toResponse(rs), today, id).stream().findFirst();
    }

    private static DisciplineGroupResponse toResponse(ResultSet rs) throws SQLException {
        Integer accountId = rs.getObject("account_id", Integer.class);
        return new DisciplineGroupResponse(
                rs.getInt("id"),
                new DisciplineReference(rs.getInt("discipline_id"), rs.getString("discipline_name"),
                        rs.getBoolean("discipline_active")),
                rs.getString("name"),
                rs.getObject("min_age", Integer.class),
                rs.getObject("max_age", Integer.class),
                gender(rs),
                rs.getObject("capacity", Integer.class),
                rs.getBoolean("is_active"),
                accountId == null ? null
                        : new AccountSummary(accountId, rs.getString("number_code"), rs.getString("account_name")),
                List.of((Integer[]) rs.getArray("billing_months").getArray()),
                rs.getLong("active_enrollments"));
    }

    private static GroupGender gender(ResultSet rs) throws SQLException {
        String gender = rs.getString("gender");
        return gender == null ? null : GroupGender.valueOf(gender);
    }

    private static DisciplineGroupListItem toItem(ResultSet rs) throws SQLException {
        Integer teacherId = rs.getObject("teacher_id", Integer.class);
        return new DisciplineGroupListItem(
                rs.getInt("id"),
                rs.getString("name"),
                new DisciplineSummary(rs.getInt("discipline_id"), rs.getString("discipline_name"),
                        rs.getString("icon"), rs.getString("color_hex"), rs.getBoolean("discipline_active")),
                rs.getObject("min_age", Integer.class),
                rs.getObject("max_age", Integer.class),
                gender(rs),
                rs.getObject("capacity", Integer.class),
                rs.getLong("active_enrollments"),
                rs.getBoolean("is_active"),
                teacherId == null ? null
                        : new TeacherSummary(teacherId, rs.getString("first_name"), rs.getString("last_name")));
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
