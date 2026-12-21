package ar.org.centroblancoynegro.gestion.collectionfollowup;

import ar.org.centroblancoynegro.gestion.collectionfollowup.CollectionFollowUpDtos.Visit;
import ar.org.centroblancoynegro.gestion.collectionfollowup.CollectionFollowUpDtos.VisitCollector;
import ar.org.centroblancoynegro.gestion.collectionfollowup.CollectionFollowUpDtos.VisitMember;
import ar.org.centroblancoynegro.gestion.collectionfollowup.CollectionFollowUpDtos.VisitPayment;
import ar.org.centroblancoynegro.gestion.members.MemberQueryRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Las carteras de los cobradores y el resultado de cada visita (US-83). Solo lectura:
 * la deuda se calcula al consultar, con los cargos pendientes de hoy.
 */
@Repository
public class CollectionFollowUpRepository {

    private static final Pattern MEMBER_NUMBER = Pattern.compile("\\d{1,9}");

    /** Una fila por cobrador con cartera en el mes; lo cobrado es lo que suman sus recibos. */
    private static final String SELECT_SUMMARIES = """
            SELECT c.id, p.first_name, p.last_name, c.is_active, c.financial_account_id,
                   COUNT(*) AS assigned,
                   COUNT(*) FILTER (WHERE ca.result = 'PENDING') AS pending,
                   COUNT(*) FILTER (WHERE ca.result = 'COLLECTED') AS collected,
                   COALESCE(SUM(py.total_amount) FILTER (WHERE ca.result = 'COLLECTED'), 0) AS collected_amount,
                   COUNT(*) FILTER (WHERE ca.result = 'ALREADY_PAID') AS already_paid,
                   COUNT(*) FILTER (WHERE ca.result = 'WILL_PAY_LATER') AS will_pay_later,
                   COUNT(*) FILTER (WHERE ca.result = 'NOT_HOME') AS not_home,
                   COUNT(*) FILTER (WHERE ca.result = 'REFUSED') AS refused,
                   COUNT(*) FILTER (WHERE ca.result = 'MOVED') AS moved
            FROM collection_assignments ca
            JOIN billing_periods bp ON bp.id = ca.billing_period_id
            JOIN collectors c ON c.id = ca.collector_id
            JOIN people p ON p.id = c.person_id
            LEFT JOIN payments py ON py.id = ca.payment_id
            WHERE bp.year = :year AND bp.month = :month
            GROUP BY c.id, p.first_name, p.last_name
            ORDER BY %s, c.id
            """.formatted(MemberQueryRepository.BY_NAME);

    /** Las pendientes primero; en cada grupo, por apellido y nombre del socio. */
    private static final String SELECT_VISITS = """
            SELECT ca.id, ca.result::text AS result, ca.visited_on, ca.visit_notes,
                   c.id AS collector_id, cp.first_name AS collector_first_name, cp.last_name AS collector_last_name,
                   m.id AS member_id, m.member_number, p.first_name, p.last_name, p.phone,
                   COALESCE((SELECT SUM(ch.amount) FROM charges ch
                             WHERE ch.member_id = m.id AND ch.status = 'PENDING'), 0) AS debt,
                   py.id AS payment_id, py.receipt_number, py.total_amount
            FROM collection_assignments ca
            JOIN billing_periods bp ON bp.id = ca.billing_period_id
            JOIN collectors c ON c.id = ca.collector_id
            JOIN people cp ON cp.id = c.person_id
            JOIN members m ON m.id = ca.member_id
            JOIN people p ON p.id = m.person_id
            LEFT JOIN payments py ON py.id = ca.payment_id
            WHERE bp.year = :year AND bp.month = :month%s
            ORDER BY ca.result <> 'PENDING', %s, ca.id
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public CollectionFollowUpRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean collectorExists(Integer collectorId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM collectors WHERE id = :id)",
                new MapSqlParameterSource("id", collectorId), Boolean.class));
    }

    /** Las cuentas de los cobradores en {@link SummaryRow#financialAccountId()}: el saldo lo pone el servicio. */
    public List<SummaryRow> findSummaries(YearMonth month) {
        return jdbc.query(SELECT_SUMMARIES, period(month), (rs, row) -> new SummaryRow(
                rs.getInt("id"),
                rs.getString("first_name"),
                rs.getString("last_name"),
                rs.getBoolean("is_active"),
                rs.getInt("financial_account_id"),
                rs.getInt("assigned"),
                rs.getInt("pending"),
                rs.getInt("collected"),
                rs.getBigDecimal("collected_amount"),
                rs.getInt("already_paid"),
                rs.getInt("will_pay_later"),
                rs.getInt("not_home"),
                rs.getInt("refused"),
                rs.getInt("moved")));
    }

    /**
     * @param collectorId {@code null}: de todos los cobradores
     * @param results     vacía: todos los resultados
     * @param search      nombre, apellido o número de socio; {@code null} o en blanco, sin buscar
     */
    public List<Visit> findVisits(YearMonth month, Integer collectorId, Collection<VisitResult> results,
                                  String search) {
        MapSqlParameterSource params = period(month);
        StringBuilder where = new StringBuilder();
        if (collectorId != null) {
            where.append(" AND ca.collector_id = :collectorId");
            params.addValue("collectorId", collectorId);
        }
        if (!results.isEmpty()) {
            where.append(" AND ca.result::text IN (:results)");
            params.addValue("results", results.stream().map(Enum::name).toList());
        }
        appendSearch(where, params, search);
        String sql = SELECT_VISITS.formatted(where, MemberQueryRepository.BY_NAME);
        return jdbc.query(sql, params, (rs, row) -> visit(rs));
    }

    /**
     * Cada palabra tiene que estar en el nombre o en el apellido, sin importar tildes ni
     * mayúsculas; un número también encuentra al socio con ese número.
     */
    private static void appendSearch(StringBuilder where, MapSqlParameterSource params, String search) {
        String text = search == null ? "" : search.strip();
        if (text.isEmpty()) {
            return;
        }
        // La coma no cuenta: en pantalla los nombres se ven como "Apellido, Nombre".
        String[] terms = text.replace(',', ' ').strip().toLowerCase(Locale.ROOT).split("\\s+");
        where.append(" AND ((TRUE");
        for (int i = 0; i < terms.length; i++) {
            if (terms[i].isEmpty()) {
                continue;
            }
            String name = "term" + i;
            String like = MemberQueryRepository.NORMALIZE.formatted(":" + name);
            where.append(" AND (").append(MemberQueryRepository.NORMALIZE.formatted("p.first_name"))
                    .append(" LIKE ").append(like)
                    .append(" OR ").append(MemberQueryRepository.NORMALIZE.formatted("p.last_name"))
                    .append(" LIKE ").append(like).append(")");
            params.addValue(name, "%" + escapeLike(terms[i]) + "%");
        }
        where.append(")");
        if (MEMBER_NUMBER.matcher(text).matches()) {
            where.append(" OR m.member_number = :memberNumber");
            params.addValue("memberNumber", Integer.parseInt(text));
        }
        where.append(")");
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static MapSqlParameterSource period(YearMonth month) {
        return new MapSqlParameterSource("year", month.getYear()).addValue("month", month.getMonthValue());
    }

    private static Visit visit(ResultSet rs) throws SQLException {
        long paymentId = rs.getLong("payment_id");
        VisitPayment payment = rs.wasNull() ? null
                : new VisitPayment(paymentId, rs.getString("receipt_number"), rs.getBigDecimal("total_amount"));
        return new Visit(
                rs.getLong("id"),
                new VisitCollector(rs.getInt("collector_id"),
                        name(rs.getString("collector_first_name"), rs.getString("collector_last_name"))),
                new VisitMember(rs.getInt("member_id"), rs.getInt("member_number"),
                        name(rs.getString("first_name"), rs.getString("last_name")), rs.getString("phone")),
                rs.getBigDecimal("debt"),
                VisitResult.valueOf(rs.getString("result")),
                rs.getObject("visited_on", LocalDate.class),
                rs.getString("visit_notes"),
                payment);
    }

    /** {@code Apellido, Nombre}, como se ven las personas en todas las pantallas. */
    static String name(String firstName, String lastName) {
        return lastName + ", " + firstName;
    }

    /** Lo que se cuenta de la cartera de un cobrador; falta el saldo de su cuenta. */
    public record SummaryRow(Integer id, String firstName, String lastName, boolean isActive,
                             Integer financialAccountId, int assigned, int pending, int collected,
                             BigDecimal collectedAmount, int alreadyPaid, int willPayLater, int notHome,
                             int refused, int moved) {
    }
}
