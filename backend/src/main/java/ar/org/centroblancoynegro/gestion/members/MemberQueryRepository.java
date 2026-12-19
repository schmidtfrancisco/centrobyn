package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.members.MemberDtos.MemberListItem;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.ProfileCategory;
import ar.org.centroblancoynegro.gestion.people.DocumentType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Listado de socios, paginado (US-2) o completo para exportar (US-11): la
 * búsqueda va sobre la persona; los filtros de estado y categoría, sobre el socio.
 */
@Repository
public class MemberQueryRepository {

    /** Minúsculas y sin tildes, para comparar y ordenar "Pérez" con "perez". */
    private static final String NORMALIZE = "translate(lower(%s), 'áéíóúüñàèìòù', 'aeiouunaeiou')";

    /** Sin tildes primero, así "Pérez, Ana" va antes que "Perez, Juan"; con tildes, solo para desempatar. */
    private static final String NAME_ORDER = NORMALIZE.formatted("p.last_name") + " %1$s, "
            + NORMALIZE.formatted("p.first_name") + " %1$s, p.last_name %1$s, p.first_name %1$s";

    /** El orden por apellido y nombre de los listados de socios; {@code p} es {@code people}. */
    public static final String BY_NAME = NAME_ORDER.formatted("ASC");

    private static final String SELECT = """
            SELECT m.id, m.member_number, m.status::text AS status, m.joined_on,
                   p.first_name, p.last_name, p.document_type::text AS document_type, p.document_number,
                   p.email, p.phone,
                   c.id AS category_id, c.name AS category_name, c.is_active AS category_active
            """;

    private static final String FROM = """
             FROM members m
             JOIN people p ON p.id = m.person_id
             JOIN member_categories c ON c.id = m.member_category_id
            """;

    /** Un número de socio cabe en un INT: hasta 9 cifras siempre. */
    private static final Pattern MEMBER_NUMBER = Pattern.compile("\\d{1,9}");

    private final JdbcTemplate jdbc;

    public MemberQueryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Página de socios que cumplen la búsqueda y los filtros; el id desempata para no repetir ni saltear. */
    public List<MemberListItem> find(MemberSearch search, int page, int size) {
        Filter filter = filter(search);
        List<Object> params = new ArrayList<>(filter.params());
        params.add(size);
        params.add((long) page * size);
        return jdbc.query(select(search, filter) + " LIMIT ? OFFSET ?", (rs, row) -> map(rs), params.toArray());
    }

    /** Todos los socios que cumplen la búsqueda y los filtros, en el orden del listado y sin paginar. */
    public List<MemberExportRow> findAll(MemberSearch search) {
        Filter filter = filter(search);
        return jdbc.query(select(search, filter), (rs, row) -> new MemberExportRow(map(rs),
                rs.getObject("joined_on", LocalDate.class), rs.getString("email"), rs.getString("phone")),
                filter.params().toArray());
    }

    private static String select(MemberSearch search, Filter filter) {
        return SELECT + FROM + filter.where() + " ORDER BY " + orderBy(search.sort(), search.descending());
    }

    /** Cuántos socios cumplen la búsqueda y los filtros, no solo los de la página. */
    public long count(MemberSearch search) {
        Filter filter = filter(search);
        Long total = jdbc.queryForObject("SELECT count(*)" + FROM + filter.where(), Long.class,
                filter.params().toArray());
        return total == null ? 0 : total;
    }

    /**
     * El orden pedido y, para desempatar, el apellido y nombre y el id. El
     * documento va con ceros a la izquierda para que "8123456" quede antes que
     * "12345678"; los socios sin documento van al final en los dos sentidos.
     */
    private static String orderBy(MemberSort sort, boolean descending) {
        String direction = descending ? "DESC" : "ASC";
        String byName = NAME_ORDER.formatted(direction);
        String tieBreak = BY_NAME + ", m.id";
        return switch (sort) {
            case NAME -> byName + ", m.id " + direction;
            case MEMBER_NUMBER -> "m.member_number " + direction + ", m.id";
            case DOCUMENT_NUMBER -> "lpad(p.document_number, 20, '0') " + direction + " NULLS LAST, " + tieBreak;
            case CATEGORY -> NORMALIZE.formatted("c.name") + " " + direction + ", c.name " + direction
                    + ", " + tieBreak;
            case STATUS -> "m.status " + direction + ", " + tieBreak;
        };
    }

    private record Filter(String where, List<Object> params) {
    }

    /**
     * El estado y la categoría se cumplen siempre. El texto coincide si cada
     * palabra está en el nombre o en el apellido, si es el documento completo
     * (con o sin puntos) o si es el número de socio.
     */
    private static Filter filter(MemberSearch search) {
        StringBuilder where = new StringBuilder(" WHERE TRUE");
        List<Object> params = new ArrayList<>();
        if (search.status() != null) {
            where.append(" AND m.status = ?::member_status");
            params.add(search.status().name());
        }
        if (search.categoryId() != null) {
            where.append(" AND m.member_category_id = ?");
            params.add(search.categoryId());
        }
        String text = search.text() == null ? "" : search.text().strip();
        if (!text.isEmpty()) {
            where.append(" AND (");
            // La coma no cuenta: en pantalla los nombres se ven como "Apellido, Nombre".
            String[] terms = text.replace(',', ' ').strip().toLowerCase(Locale.ROOT).split("\\s+");
            if (terms.length == 1 && terms[0].isEmpty()) {
                where.append("FALSE");
            } else {
                where.append("(TRUE");
                for (String term : terms) {
                    where.append(" AND (").append(NORMALIZE.formatted("p.first_name"))
                            .append(" LIKE ").append(NORMALIZE.formatted("?"))
                            .append(" OR ").append(NORMALIZE.formatted("p.last_name"))
                            .append(" LIKE ").append(NORMALIZE.formatted("?")).append(")");
                    String like = "%" + escapeLike(term) + "%";
                    params.add(like);
                    params.add(like);
                }
                where.append(")");
            }
            // Los documentos se guardan sin puntos ni espacios y en mayúsculas.
            String document = text.replaceAll("[.\\s]", "").toUpperCase(Locale.ROOT);
            if (!document.isEmpty()) {
                where.append(" OR p.document_number = ?");
                params.add(document);
            }
            if (MEMBER_NUMBER.matcher(text).matches()) {
                where.append(" OR m.member_number = ?");
                params.add(Integer.parseInt(text));
            }
            where.append(")");
        }
        return new Filter(where.toString(), params);
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static MemberListItem map(ResultSet rs) throws SQLException {
        String documentType = rs.getString("document_type");
        return new MemberListItem(
                rs.getInt("id"),
                rs.getInt("member_number"),
                rs.getString("first_name"),
                rs.getString("last_name"),
                documentType == null ? null : DocumentType.valueOf(documentType),
                rs.getString("document_number"),
                new ProfileCategory(rs.getInt("category_id"), rs.getString("category_name"),
                        rs.getBoolean("category_active")),
                MemberStatus.valueOf(rs.getString("status")));
    }
}
