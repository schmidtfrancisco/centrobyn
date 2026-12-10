package ar.org.centroblancoynegro.gestion.people;

import ar.org.centroblancoynegro.gestion.people.PeopleDtos.MemberSummary;
import ar.org.centroblancoynegro.gestion.people.PeopleDtos.PersonSearchResult;
import ar.org.centroblancoynegro.gestion.people.PeopleDtos.ThirdPartySummary;
import ar.org.centroblancoynegro.gestion.people.PeopleDtos.UserSummary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Buscador de personas: va contra {@code people}, no contra los roles. Cada
 * resultado dice además si la persona ya es socia, profesora, responsable
 * de un socio, tercero, cobradora o usuaria.
 */
@Repository
public class PersonSearchRepository {

    public static final int LIMIT = 20;

    /** Minúsculas y sin tildes, para comparar "Fernández" con "fernandez". */
    private static final String NORMALIZE = "translate(lower(%s), 'áéíóúüñàèìòù', 'aeiouunaeiou')";

    private static final String SELECT = """
            SELECT p.id, p.first_name, p.last_name, p.document_type::text AS document_type,
                   p.document_number, p.birth_date, p.email, p.phone, p.address,
                   m.id AS member_id, m.member_number, m.status::text AS member_status,
                   EXISTS (SELECT 1 FROM teachers t WHERE t.person_id = p.id) AS is_teacher,
                   EXISTS (SELECT 1 FROM member_guardians mg
                           JOIN members gm ON gm.id = mg.member_id AND gm.status = 'ACTIVE'
                           WHERE mg.guardian_person_id = p.id) AS is_guardian,
                   tp.id AS third_party_id, tp.legal_name AS third_party_name,
                   EXISTS (SELECT 1 FROM collectors c WHERE c.person_id = p.id AND c.is_active) AS is_collector,
                   u.id AS user_id, u.is_active AS user_active
            FROM people p
            LEFT JOIN members m ON m.person_id = p.id
            LEFT JOIN users u ON u.person_id = p.id
            LEFT JOIN LATERAL (SELECT t.id, t.legal_name FROM third_parties t
                               WHERE t.person_id = p.id ORDER BY t.id LIMIT 1) tp ON true
            """;

    private static final String ORDER = " ORDER BY p.last_name, p.first_name, p.id LIMIT " + LIMIT;

    private final JdbcTemplate jdbc;

    public PersonSearchRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Cada palabra del texto tiene que aparecer en el nombre, el apellido o el
     * número de documento (sin tener en cuenta los puntos del documento).
     */
    public List<PersonSearchResult> search(String text) {
        List<String> terms = List.of(text.strip().toLowerCase(Locale.ROOT).split("\\s+"));
        StringBuilder where = new StringBuilder(" WHERE true");
        List<Object> params = new ArrayList<>();
        for (String term : terms) {
            String like = "%" + escapeLike(term) + "%";
            String digits = term.replace(".", "");
            where.append(" AND (").append(NORMALIZE.formatted("p.first_name")).append(" LIKE ")
                    .append(NORMALIZE.formatted("?"))
                    .append(" OR ").append(NORMALIZE.formatted("p.last_name")).append(" LIKE ")
                    .append(NORMALIZE.formatted("?"))
                    .append(" OR replace(p.document_number, '.', '') LIKE ?)");
            params.add(like);
            params.add(like);
            params.add("%" + escapeLike(digits.isEmpty() ? term : digits) + "%");
        }
        return jdbc.query(SELECT + where + ORDER, (rs, row) -> map(rs), params.toArray());
    }

    /** Coincidencia exacta del mail, sin distinguir mayúsculas. */
    public List<PersonSearchResult> findByEmail(String email) {
        return jdbc.query(SELECT + " WHERE lower(p.email) = lower(?)" + ORDER, (rs, row) -> map(rs),
                email.strip());
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static PersonSearchResult map(ResultSet rs) throws SQLException {
        Date birthDate = rs.getDate("birth_date");
        int memberId = rs.getInt("member_id");
        MemberSummary member = rs.wasNull() ? null
                : new MemberSummary(memberId, rs.getInt("member_number"), rs.getString("member_status"));
        int thirdPartyId = rs.getInt("third_party_id");
        ThirdPartySummary thirdParty = rs.wasNull() ? null
                : new ThirdPartySummary(thirdPartyId, rs.getString("third_party_name"));
        int userId = rs.getInt("user_id");
        UserSummary user = rs.wasNull() ? null : new UserSummary(userId, rs.getBoolean("user_active"));
        return new PersonSearchResult(
                rs.getInt("id"),
                rs.getString("first_name"),
                rs.getString("last_name"),
                rs.getString("document_type"),
                rs.getString("document_number"),
                birthDate == null ? null : birthDate.toLocalDate(),
                rs.getString("email"),
                rs.getString("phone"),
                rs.getString("address"),
                member,
                rs.getBoolean("is_teacher"),
                rs.getBoolean("is_guardian"),
                thirdParty,
                rs.getBoolean("is_collector"),
                user);
    }
}
