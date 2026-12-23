package ar.org.centroblancoynegro.gestion.thirdparties;

import ar.org.centroblancoynegro.gestion.thirdparties.ThirdPartyDtos.PersonSummary;
import ar.org.centroblancoynegro.gestion.thirdparties.ThirdPartyDtos.ThirdPartyListItem;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Listado paginado de terceros, activos e inactivos, con la búsqueda por
 * razón social o CUIT.
 */
@Repository
public class ThirdPartyQueryRepository {

    /** Minúsculas y sin tildes, para comparar y ordenar "Ñandú" o "Óptica" como se espera. */
    private static final String NORMALIZE = "translate(lower(%s), 'áéíóúüñàèìòù', 'aeiouunaeiou')";

    private static final String FROM = """
             FROM third_parties tp
             LEFT JOIN people p ON p.id = tp.person_id
            """;

    private final JdbcTemplate jdbc;

    public ThirdPartyQueryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Página de terceros que coinciden con la búsqueda; el id desempata para no repetir ni saltear. */
    public List<ThirdPartyListItem> find(String search, int page, int size, boolean activeOnly) {
        Filter filter = filter(search, activeOnly);
        List<Object> params = new ArrayList<>(filter.params());
        params.add(size);
        params.add((long) page * size);
        String sql = "SELECT tp.id, tp.legal_name, tp.tax_id, tp.is_active,"
                + " p.id AS person_id, p.first_name, p.last_name"
                + FROM + filter.where()
                + " ORDER BY " + NORMALIZE.formatted("tp.legal_name") + ", tp.legal_name, tp.id"
                + " LIMIT ? OFFSET ?";
        return jdbc.query(sql, (rs, row) -> map(rs), params.toArray());
    }

    /** Cuántos terceros coinciden con la búsqueda. */
    public long count(String search, boolean activeOnly) {
        Filter filter = filter(search, activeOnly);
        Long total = jdbc.queryForObject("SELECT count(*)" + FROM + filter.where(), Long.class,
                filter.params().toArray());
        return total == null ? 0 : total;
    }

    private record Filter(String where, List<Object> params) {
    }

    /**
     * La razón social contiene el texto (sin distinguir mayúsculas ni tildes),
     * o el CUIT contiene los dígitos del texto sin sus guiones.
     */
    private static Filter filter(String search, boolean activeOnly) {
        if (search == null || search.isBlank()) {
            return new Filter(activeOnly ? " WHERE tp.is_active" : "", List.of());
        }
        String text = search.strip().toLowerCase(Locale.ROOT);
        List<Object> params = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE (")
                .append(NORMALIZE.formatted("tp.legal_name")).append(" LIKE ").append(NORMALIZE.formatted("?"));
        params.add("%" + escapeLike(text) + "%");
        String digits = text.replace("-", "");
        if (!digits.isEmpty() && digits.chars().allMatch(Character::isDigit)) {
            where.append(" OR tp.tax_id LIKE ?");
            params.add("%" + digits + "%");
        }
        where.append(")");
        if (activeOnly) {
            where.append(" AND tp.is_active");
        }
        return new Filter(where.toString(), params);
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static ThirdPartyListItem map(ResultSet rs) throws SQLException {
        int personId = rs.getInt("person_id");
        PersonSummary person = rs.wasNull() ? null
                : new PersonSummary(personId, rs.getString("first_name"), rs.getString("last_name"));
        return new ThirdPartyListItem(
                rs.getInt("id"),
                rs.getString("legal_name"),
                rs.getString("tax_id"),
                person,
                rs.getBoolean("is_active"));
    }
}
