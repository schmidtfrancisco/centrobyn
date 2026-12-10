package ar.org.centroblancoynegro.gestion.teachers;

import ar.org.centroblancoynegro.gestion.people.DocumentType;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.ActiveGroup;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.DisciplineSummary;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.ProfilePerson;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.ProfileThirdParty;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.TeacherGroup;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.TeacherListItem;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.TeacherProfileResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Lectura de los profesores: el listado, con sus grupos vigentes ({@code group_teachers}), la ficha
 * y los grupos vigentes que impiden desactivar a uno.
 */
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

    /** Una persona es profesor y tercero una sola vez: sale a lo sumo una fila. */
    private static final String SELECT_PROFILE = """
            SELECT t.id, t.is_active, t.hired_on, t.notes,
                   p.id AS person_id, p.first_name, p.last_name, p.document_type::text AS document_type,
                   p.document_number, p.birth_date, p.email, p.phone, p.address,
                   tp.id AS third_party_id, tp.legal_name, tp.is_active AS third_party_active,
                   EXISTS (SELECT 1 FROM members m
                           WHERE m.person_id = p.id AND m.status = 'ACTIVE') AS is_member,
                   EXISTS (SELECT 1 FROM member_guardians mg
                           JOIN members gm ON gm.id = mg.member_id AND gm.status = 'ACTIVE'
                           WHERE mg.guardian_person_id = p.id) AS is_guardian,
                   EXISTS (SELECT 1 FROM collectors c
                           WHERE c.person_id = p.id AND c.is_active) AS is_collector
            FROM teachers t
            JOIN people p ON p.id = t.person_id
            LEFT JOIN third_parties tp ON tp.person_id = p.id
            WHERE t.id = ?
            """;

    /** Las asignaciones vigentes: el grupo está activo y su disciplina también. */
    private static final String SELECT_ACTIVE_GROUPS = """
            SELECT g.id, g.name, gt.role::text AS role, d.id AS discipline_id, d.name AS discipline_name,
                   d.icon, d.color_hex
            FROM group_teachers gt
            JOIN discipline_groups g ON g.id = gt.discipline_group_id AND g.is_active
            JOIN disciplines d ON d.id = g.discipline_id AND d.is_active
            WHERE gt.teacher_id = ?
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

    /** Activo o inactivo; vacío si no existe. */
    public Optional<TeacherProfileResponse> findProfile(Integer id) {
        return jdbc.query(SELECT_PROFILE, (rs, row) -> toProfile(rs), id).stream().findFirst();
    }

    /** Los grupos vigentes del profesor, sin un orden en particular. */
    public List<ActiveGroup> findActiveGroups(Integer teacherId) {
        return jdbc.query(SELECT_ACTIVE_GROUPS, (rs, row) -> new ActiveGroup(rs.getInt("id"), rs.getString("name"),
                TeacherRole.valueOf(rs.getString("role")),
                new DisciplineSummary(rs.getInt("discipline_id"), rs.getString("discipline_name"),
                        rs.getString("icon"), rs.getString("color_hex"))), teacherId);
    }

    private static TeacherProfileResponse toProfile(ResultSet rs) throws SQLException {
        String documentType = rs.getString("document_type");
        ProfilePerson person = new ProfilePerson(rs.getInt("person_id"), rs.getString("first_name"),
                rs.getString("last_name"), documentType == null ? null : DocumentType.valueOf(documentType),
                rs.getString("document_number"), rs.getObject("birth_date", LocalDate.class),
                rs.getString("email"), rs.getString("phone"), rs.getString("address"));
        ProfileThirdParty thirdParty = rs.getObject("third_party_id") == null ? null
                : new ProfileThirdParty(rs.getInt("third_party_id"), rs.getString("legal_name"),
                        rs.getBoolean("third_party_active"));
        List<OtherRole> otherRoles = new ArrayList<>();
        if (rs.getBoolean("is_member")) {
            otherRoles.add(OtherRole.MEMBER);
        }
        if (rs.getBoolean("is_guardian")) {
            otherRoles.add(OtherRole.GUARDIAN);
        }
        if (thirdParty != null && thirdParty.isActive()) {
            otherRoles.add(OtherRole.THIRD_PARTY);
        }
        if (rs.getBoolean("is_collector")) {
            otherRoles.add(OtherRole.COLLECTOR);
        }
        return new TeacherProfileResponse(rs.getInt("id"), rs.getBoolean("is_active"),
                rs.getObject("hired_on", LocalDate.class), rs.getString("notes"), person, thirdParty,
                List.copyOf(otherRoles));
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
