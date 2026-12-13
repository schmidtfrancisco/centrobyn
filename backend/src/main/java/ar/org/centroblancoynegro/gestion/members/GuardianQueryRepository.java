package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.members.GuardianDtos.GuardedMember;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Lo que la pantalla de responsables muestra de cada persona además del vínculo. */
@Repository
public class GuardianQueryRepository {

    private static final String ROLES = """
            SELECT p.id,
                   EXISTS (SELECT 1 FROM members m WHERE m.person_id = p.id AND m.status = 'ACTIVE') AS is_member,
                   EXISTS (SELECT 1 FROM teachers t WHERE t.person_id = p.id AND t.is_active) AS is_teacher,
                   EXISTS (SELECT 1 FROM third_parties tp WHERE tp.person_id = p.id AND tp.is_active)
                       AS is_third_party,
                   EXISTS (SELECT 1 FROM collectors c WHERE c.person_id = p.id AND c.is_active) AS is_collector
            FROM people p
            WHERE p.id IN (:ids)
            """;

    private static final String GUARDED = """
            SELECT mg.guardian_person_id, m.id, p.first_name, p.last_name
            FROM member_guardians mg
            JOIN members m ON m.id = mg.member_id
            JOIN people p ON p.id = m.person_id
            WHERE mg.guardian_person_id IN (:ids)
            ORDER BY p.last_name, p.first_name, m.id
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public GuardianQueryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Los roles vigentes de cada persona, sin contar el de responsable. */
    public Map<Integer, List<GuardianRole>> otherRoles(Collection<Integer> personIds) {
        Map<Integer, List<GuardianRole>> roles = new HashMap<>();
        if (personIds.isEmpty()) {
            return roles;
        }
        jdbc.query(ROLES, Map.of("ids", personIds), rs -> {
            List<GuardianRole> list = new ArrayList<>();
            if (rs.getBoolean("is_member")) {
                list.add(GuardianRole.MEMBER);
            }
            if (rs.getBoolean("is_teacher")) {
                list.add(GuardianRole.TEACHER);
            }
            if (rs.getBoolean("is_third_party")) {
                list.add(GuardianRole.THIRD_PARTY);
            }
            if (rs.getBoolean("is_collector")) {
                list.add(GuardianRole.COLLECTOR);
            }
            roles.put(rs.getInt("id"), List.copyOf(list));
        });
        return roles;
    }

    /** Los socios de los que es responsable cada persona, activos o dados de baja. */
    public Map<Integer, List<GuardedMember>> guardianOf(Collection<Integer> personIds) {
        Map<Integer, List<GuardedMember>> guarded = new HashMap<>();
        if (personIds.isEmpty()) {
            return guarded;
        }
        jdbc.query(GUARDED, Map.of("ids", personIds), rs -> {
            guarded.computeIfAbsent(rs.getInt("guardian_person_id"), id -> new ArrayList<>())
                    .add(new GuardedMember(rs.getInt("id"), rs.getString("first_name"), rs.getString("last_name")));
        });
        return guarded;
    }
}
