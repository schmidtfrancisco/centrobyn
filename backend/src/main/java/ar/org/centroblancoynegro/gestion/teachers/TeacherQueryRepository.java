package ar.org.centroblancoynegro.gestion.teachers;

import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.DisciplineSummary;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.TeacherGroup;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.TeacherListItem;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Lectura de los profesores con sus grupos vigentes, que salen de {@code group_teachers}. */
@Repository
public class TeacherQueryRepository {

    /** Minúsculas y sin tildes, para comparar "Ávalos" con "avalos". */
    private static final String NORMALIZE = "translate(lower(%s), 'áéíóúüñàèìòù', 'aeiouunaeiou')";

    /** Una fila por grupo vigente; el profesor que no tiene ninguno sale igual, en una sola. */
    private static final String SELECT = """
            SELECT t.id, p.first_name, p.last_name, p.phone, t.is_active,
                   g.id AS group_id, g.name AS group_name, gt.role::text AS role,
                   d.id AS discipline_id, d.name AS discipline_name, d.icon, d.color_hex
            FROM teachers t
            JOIN people p ON p.id = t.person_id
            LEFT JOIN (group_teachers gt
                       JOIN discipline_groups g ON g.id = gt.discipline_group_id AND g.is_active
                       JOIN disciplines d ON d.id = g.discipline_id AND d.is_active)
                   ON gt.teacher_id = t.id
            WHERE TRUE
            """;

    /** Aparte del JOIN: el profesor que cumple trae todos sus grupos, no solo los de esa disciplina. */
    private static final String HAS_GROUP_OF_DISCIPLINE = """
             AND EXISTS (SELECT 1 FROM group_teachers fgt
                         JOIN discipline_groups fg ON fg.id = fgt.discipline_group_id AND fg.is_active
                         JOIN disciplines fd ON fd.id = fg.discipline_id AND fd.is_active
                         WHERE fgt.teacher_id = t.id AND fd.id = ?)
            """;

    private final JdbcTemplate jdbc;

    public TeacherQueryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Los que cumplen todos los filtros, sin un orden en particular. Cada palabra
     * buscada tiene que aparecer en el nombre o en el apellido, en cualquier orden.
     */
    public Collection<TeacherListItem> find(String search, Integer disciplineId, boolean includeInactive) {
        StringBuilder sql = new StringBuilder(SELECT);
        List<Object> params = new ArrayList<>();
        if (!includeInactive) {
            sql.append(" AND t.is_active");
        }
        if (search != null && !search.isBlank()) {
            // La coma no cuenta: en pantalla los nombres se ven como "Apellido, Nombre".
            for (String term : search.replace(',', ' ').strip().toLowerCase(Locale.ROOT).split("\\s+")) {
                sql.append(" AND (").append(NORMALIZE.formatted("p.first_name"))
                        .append(" LIKE ").append(NORMALIZE.formatted("?"))
                        .append(" OR ").append(NORMALIZE.formatted("p.last_name"))
                        .append(" LIKE ").append(NORMALIZE.formatted("?")).append(")");
                String like = "%" + escapeLike(term) + "%";
                params.add(like);
                params.add(like);
            }
        }
        if (disciplineId != null) {
            sql.append(HAS_GROUP_OF_DISCIPLINE);
            params.add(disciplineId);
        }

        Map<Integer, TeacherListItem> teachers = new LinkedHashMap<>();
        jdbc.query(sql.toString(), rs -> {
            int id = rs.getInt("id");
            TeacherListItem teacher = teachers.get(id);
            if (teacher == null) {
                teacher = toTeacher(rs);
                teachers.put(id, teacher);
            }
            if (rs.getObject("group_id") != null) {
                teacher.groups().add(toGroup(rs));
            }
        }, params.toArray());
        return teachers.values();
    }

    private static TeacherListItem toTeacher(ResultSet rs) throws SQLException {
        return new TeacherListItem(rs.getInt("id"), rs.getString("first_name"), rs.getString("last_name"),
                rs.getString("phone"), rs.getBoolean("is_active"), new ArrayList<>());
    }

    private static TeacherGroup toGroup(ResultSet rs) throws SQLException {
        return new TeacherGroup(rs.getInt("group_id"), rs.getString("group_name"),
                TeacherRole.valueOf(rs.getString("role")),
                new DisciplineSummary(rs.getInt("discipline_id"), rs.getString("discipline_name"),
                        rs.getString("icon"), rs.getString("color_hex")));
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
