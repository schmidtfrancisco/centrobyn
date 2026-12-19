package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.CategoryReference;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.DisciplineReference;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.GroupReference;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptQueryRepository;
import ar.org.centroblancoynegro.gestion.billableconcepts.ChargeType;
import ar.org.centroblancoynegro.gestion.charges.ChargeListDtos.ChargeGroup;
import ar.org.centroblancoynegro.gestion.charges.ChargeListDtos.GroupTotal;
import ar.org.centroblancoynegro.gestion.charges.ChargeListDtos.ListedBilledTo;
import ar.org.centroblancoynegro.gestion.charges.ChargeListDtos.ListedCharge;
import ar.org.centroblancoynegro.gestion.charges.ChargeListDtos.ListedConcept;
import ar.org.centroblancoynegro.gestion.charges.ChargeListDtos.ListedMember;
import ar.org.centroblancoynegro.gestion.charges.ChargeListDtos.ListedPeriod;
import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import ar.org.centroblancoynegro.gestion.members.MemberQueryRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

/** El listado de cargos emitidos (US-45): la página, el desglose y los totales. Solo lectura. */
@Repository
public class ChargeListRepository {

    /**
     * A la disciplina se llega por el concepto y no por la inscripción: así también
     * están los cargos de media cuota y los emitidos a mano. Solo los conceptos de
     * actividad tienen grupo.
     */
    private static final String FROM = """
            FROM charges c
            JOIN billing_periods bp ON bp.id = c.billing_period_id
            JOIN members m ON m.id = c.member_id
            JOIN people p ON p.id = m.person_id
            JOIN member_categories cat ON cat.id = m.member_category_id
            JOIN people bt ON bt.id = c.billed_to_person_id
            JOIN billable_concepts bc ON bc.id = c.concept_id
            LEFT JOIN member_categories bcc ON bcc.id = bc.member_category_id
            LEFT JOIN discipline_groups g ON g.id = bc.discipline_group_id
            LEFT JOIN disciplines d ON d.id = g.discipline_id
            """;

    private static final String SELECT = """
            SELECT c.id, c.description, c.amount, c.status::text AS status, c.charge_type::text AS charge_type,
                   COALESCE(c.due_date, bp.due_date) AS due_date, c.due_date IS NOT NULL AS own_due_date,
                   c.created_at, c.cancelled_on, c.cancelled_reason,
                   %s AS in_debit,
                   bp.id AS period_id, bp.year, bp.month,
                   m.id AS member_id, m.member_number, p.first_name, p.last_name,
                   cat.id AS category_id, cat.name AS category_name,
                   bt.id AS billed_to_id, bt.first_name AS billed_to_first_name, bt.last_name AS billed_to_last_name,
                   bc.id AS concept_id, bc.charge_type::text AS concept_type, bc.name AS concept_name,
                   bcc.id AS concept_category_id, bcc.name AS concept_category_name,
                   g.id AS group_id, g.name AS group_name,
                   d.id AS discipline_id, d.name AS discipline_name
            """.formatted(DebitLock.CONDITION);

    /** Cuota societaria, actividades por nombre de disciplina y esporádicos. */
    private static final String GROUP_ORDER = """
            CASE c.charge_type WHEN 'MEMBERSHIP' THEN 1 WHEN 'ACTIVITY' THEN 2 ELSE 3 END,
            %s, d.name, d.id
            """.formatted(MemberQueryRepository.NORMALIZE.formatted("d.name"));

    /** Dentro de cada agrupación, por apellido y nombre; un mismo socio, del período más viejo al más reciente. */
    private static final String ORDER = " ORDER BY " + GROUP_ORDER + ", " + MemberQueryRepository.BY_NAME
            + ", m.id, bp.year, bp.month, c.id";

    private static final String TOTALS = """
            SELECT c.charge_type::text AS charge_type, d.id AS discipline_id, d.name AS discipline_name,
                   count(*) AS listed,
                   count(*) FILTER (WHERE c.status <> 'CANCELLED') AS counted,
                   COALESCE(sum(c.amount) FILTER (WHERE c.status <> 'CANCELLED'), 0) AS total_amount
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public ChargeListRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<ListedCharge> find(ChargeSearch search, int page, int size) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String sql = SELECT + FROM + where(search, params) + ORDER + " LIMIT :limit OFFSET :offset";
        params.addValue("limit", size).addValue("offset", (long) page * size);
        return jdbc.query(sql, params, (rs, row) -> charge(rs));
    }

    /**
     * El total de una agrupación.
     *
     * @param listed cuántos cargos tiene, anulados incluidos
     */
    public record GroupRow(GroupTotal group, long listed) {
    }

    /** Las agrupaciones de todos los cargos que cumplen los filtros, en el orden del listado. */
    public List<GroupRow> totals(ChargeSearch search) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String sql = TOTALS + FROM + where(search, params)
                + " GROUP BY c.charge_type, d.id, d.name ORDER BY " + GROUP_ORDER;
        return jdbc.query(sql, params, (rs, row) -> new GroupRow(
                new GroupTotal(ChargeType.valueOf(rs.getString("charge_type")), discipline(rs),
                        rs.getLong("counted"), rs.getBigDecimal("total_amount")),
                rs.getLong("listed")));
    }

    /** Si existen todos los períodos pedidos. */
    public boolean periodsExist(Set<Integer> ids) {
        return allExist("billing_periods", ids);
    }

    /** Si existen todos los conceptos pedidos, activos o no. */
    public boolean conceptsExist(Set<Integer> ids) {
        return allExist("billable_concepts", ids);
    }

    public boolean disciplineExists(int id) {
        return allExist("disciplines", Set.of(id));
    }

    public boolean categoryExists(int id) {
        return allExist("member_categories", Set.of(id));
    }

    private boolean allExist(String table, Set<Integer> ids) {
        if (ids.isEmpty()) {
            return true;
        }
        Integer found = jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE id IN (:ids)",
                new MapSqlParameterSource("ids", ids), Integer.class);
        return found != null && found == ids.size();
    }

    private static String where(ChargeSearch search, MapSqlParameterSource params) {
        StringBuilder where = new StringBuilder(" WHERE c.billing_period_id IN (:periodIds)");
        params.addValue("periodIds", search.periodIds());
        if (!search.statuses().isEmpty()) {
            where.append(" AND c.status::text IN (:statuses)");
            params.addValue("statuses", search.statuses().stream().map(Enum::name).toList());
        }
        if (!search.conceptIds().isEmpty()) {
            where.append(" AND c.concept_id IN (:conceptIds)");
            params.addValue("conceptIds", search.conceptIds());
        }
        if (search.disciplineId() != null) {
            where.append(" AND d.id = :disciplineId");
            params.addValue("disciplineId", search.disciplineId());
        }
        if (search.categoryId() != null) {
            where.append(" AND m.member_category_id = :categoryId");
            params.addValue("categoryId", search.categoryId());
        }
        String text = search.text() == null ? "" : search.text().strip();
        if (!text.isEmpty()) {
            // La coma no cuenta: en pantalla los nombres se ven como "Apellido, Nombre".
            String[] terms = text.replace(',', ' ').strip().split("\\s+");
            for (int i = 0; i < terms.length; i++) {
                if (terms[i].isEmpty()) {
                    where.append(" AND FALSE");
                    continue;
                }
                String term = MemberQueryRepository.NORMALIZE.formatted(":term" + i);
                where.append(" AND (strpos(%s, %s) > 0 OR strpos(%s, %s) > 0)".formatted(
                        MemberQueryRepository.NORMALIZE.formatted("p.last_name"), term,
                        MemberQueryRepository.NORMALIZE.formatted("p.first_name"), term));
                params.addValue("term" + i, terms[i]);
            }
        }
        return where.toString();
    }

    private static ListedCharge charge(ResultSet rs) throws SQLException {
        return new ListedCharge(
                rs.getLong("id"),
                rs.getString("description"),
                rs.getBigDecimal("amount"),
                ChargeStatus.valueOf(rs.getString("status")),
                rs.getObject("due_date", LocalDate.class),
                rs.getBoolean("own_due_date"),
                rs.getObject("created_at", OffsetDateTime.class).atZoneSameInstant(ClockConfig.CLUB_ZONE).toLocalDate(),
                rs.getObject("cancelled_on", LocalDate.class),
                rs.getString("cancelled_reason"),
                rs.getBoolean("in_debit"),
                new ListedPeriod(rs.getInt("period_id"), rs.getInt("year"), rs.getInt("month")),
                new ListedMember(rs.getInt("member_id"), rs.getInt("member_number"), rs.getString("first_name"),
                        rs.getString("last_name"),
                        new CategoryReference(rs.getInt("category_id"), rs.getString("category_name"))),
                new ListedBilledTo(rs.getInt("billed_to_id"), rs.getString("billed_to_first_name"),
                        rs.getString("billed_to_last_name")),
                concept(rs),
                new ChargeGroup(ChargeType.valueOf(rs.getString("charge_type")), discipline(rs)));
    }

    private static ListedConcept concept(ResultSet rs) throws SQLException {
        Integer groupId = rs.getObject("group_id", Integer.class);
        GroupReference group = groupId == null ? null
                : new GroupReference(groupId, rs.getString("group_name"), discipline(rs));
        Integer categoryId = rs.getObject("concept_category_id", Integer.class);
        CategoryReference category = categoryId == null ? null
                : new CategoryReference(categoryId, rs.getString("concept_category_name"));
        return new ListedConcept(rs.getInt("concept_id"), ChargeType.valueOf(rs.getString("concept_type")),
                BillableConceptQueryRepository.fullName(rs.getString("concept_name"), group, category));
    }

    private static DisciplineReference discipline(ResultSet rs) throws SQLException {
        Integer id = rs.getObject("discipline_id", Integer.class);
        return id == null ? null : new DisciplineReference(id, rs.getString("discipline_name"));
    }
}
