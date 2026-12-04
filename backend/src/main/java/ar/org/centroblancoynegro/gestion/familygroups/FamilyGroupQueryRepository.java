package ar.org.centroblancoynegro.gestion.familygroups;

import ar.org.centroblancoynegro.gestion.familygroups.FamilyGroupDtos.FamilyGroupResponse;
import ar.org.centroblancoynegro.gestion.familygroups.FamilyGroupDtos.GroupMember;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Búsquedas de grupos familiares activos, cada uno con sus socios. Primero se
 * eligen los grupos y después se traen sus integrantes en una sola consulta.
 */
@Repository
public class FamilyGroupQueryRepository {

    public static final int LIMIT = 20;

    private static final String NORMALIZE = "translate(lower(%s), 'áéíóúüñàèìòù', 'aeiouunaeiou')";

    /** Por el nombre del grupo o el nombre o apellido de un integrante. */
    private static final String SEARCH = """
            SELECT g.id FROM family_groups g
            WHERE g.is_active
              AND (%1$s LIKE %2$s
                   OR EXISTS (SELECT 1 FROM members m JOIN people p ON p.id = m.person_id
                              WHERE m.family_group_id = g.id
                                AND (%3$s LIKE %2$s OR %4$s LIKE %2$s
                                     OR %5$s LIKE %2$s)))
            ORDER BY g.name, g.id
            LIMIT %6$d
            """.formatted(NORMALIZE.formatted("g.name"), NORMALIZE.formatted("?"),
            NORMALIZE.formatted("p.first_name"), NORMALIZE.formatted("p.last_name"),
            NORMALIZE.formatted("p.last_name || ' ' || p.first_name"), LIMIT);

    /** Los grupos de los socios de los que la persona es responsable. */
    private static final String BY_GUARDIAN = """
            SELECT DISTINCT g.id, g.name FROM family_groups g
            JOIN members m ON m.family_group_id = g.id
            JOIN member_guardians mg ON mg.member_id = m.id
            WHERE g.is_active AND mg.guardian_person_id = ?
            ORDER BY g.name, g.id
            """;

    private static final String GROUPS = """
            SELECT g.id, g.name FROM family_groups g WHERE g.id = ANY (?)
            """;

    private static final String MEMBERS = """
            SELECT m.family_group_id, m.id, p.first_name, p.last_name, m.member_number, m.status::text AS status
            FROM members m JOIN people p ON p.id = m.person_id
            WHERE m.family_group_id = ANY (?)
            ORDER BY m.member_number
            """;

    private final JdbcTemplate jdbc;

    public FamilyGroupQueryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<FamilyGroupResponse> search(String text) {
        String like = "%" + escapeLike(text.strip().toLowerCase(Locale.ROOT)) + "%";
        List<Integer> ids = jdbc.queryForList(SEARCH, Integer.class, like, like, like, like);
        return withMembers(ids);
    }

    public List<FamilyGroupResponse> findByGuardian(Integer personId) {
        List<Integer> ids = jdbc.query(BY_GUARDIAN, (rs, row) -> rs.getInt("id"), personId);
        return withMembers(ids);
    }

    /** Los grupos en el orden recibido, cada uno con sus socios ordenados por número. */
    private List<FamilyGroupResponse> withMembers(List<Integer> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<Integer, String> names = new LinkedHashMap<>();
        Map<Integer, List<GroupMember>> members = new LinkedHashMap<>();
        for (Integer id : ids) {
            names.put(id, null);
            members.put(id, new ArrayList<>());
        }
        jdbc.query(GROUPS, ps -> ps.setArray(1, ps.getConnection().createArrayOf("integer", ids.toArray())),
                rs -> {
                    names.put(rs.getInt("id"), rs.getString("name"));
                });
        jdbc.query(MEMBERS, ps -> ps.setArray(1, ps.getConnection().createArrayOf("integer", ids.toArray())),
                rs -> {
                    members.get(rs.getInt("family_group_id")).add(new GroupMember(
                            rs.getInt("id"), rs.getString("first_name"), rs.getString("last_name"),
                            rs.getInt("member_number"), rs.getString("status")));
                });
        return ids.stream().map(id -> new FamilyGroupResponse(id, names.get(id), members.get(id))).toList();
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
