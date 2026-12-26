package ar.org.centroblancoynegro.gestion.payments;

import ar.org.centroblancoynegro.gestion.payments.PaymentDtos.NamedReference;
import ar.org.centroblancoynegro.gestion.payments.PaymentQueryDtos.*;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static ar.org.centroblancoynegro.gestion.members.MemberQueryRepository.NORMALIZE;

@Repository
class PaymentQueryRepository {
    private static final String BASE = """
            SELECT p.*, %s AS matched_payer, %s AS matched_charges, %s AS matched_receipt
            FROM payments p
            WHERE true
            """;
    private static final String MATCHED_CHARGES = """
            CASE WHEN p.status = 'ACTIVE' THEN EXISTS (
                SELECT 1 FROM charges c
                JOIN members m ON m.id = c.member_id
                JOIN matching_people mp ON mp.id = m.person_id
                WHERE c.payment_id = p.id
            ) ELSE EXISTS (
                SELECT 1 FROM cancelled_payment_charges cpc
                JOIN charges c ON c.id = cpc.charge_id
                JOIN members m ON m.id = c.member_id
                JOIN matching_people mp ON mp.id = m.person_id
                WHERE cpc.payment_id = p.id
            ) END
            """;
    private static final String ROWS = """
            SELECT p.*, payer.last_name || ', ' || payer.first_name AS payer_name,
                   pm.name AS method_name, fa.name AS account_name,
                   canceller.last_name || ', ' || canceller.first_name AS canceller_name
            FROM (%s) p
            JOIN payment_methods pm ON pm.id = p.payment_method_id
            JOIN financial_accounts fa ON fa.id = p.financial_account_id
            LEFT JOIN people payer ON payer.id = p.payer_person_id
            LEFT JOIN users u ON u.id = p.cancelled_by_user_id
            LEFT JOIN people canceller ON canceller.id = u.person_id
            """;
    private static final String ORDER = """
             ORDER BY p.paid_on DESC, substring(p.receipt_number from '[0-9]+$')::numeric DESC NULLS LAST,
                      p.receipt_number DESC, p.id DESC
            """;
    private static final String COVERED = """
            WITH selected AS (SELECT unnest(:ids) AS id)
            SELECT linked.payment_id, c.id, c.description, linked.amount, m.id AS member_id,
                   m.member_number, person.last_name || ', ' || person.first_name AS member_name
            FROM (
                SELECT c.payment_id, c.id AS charge_id, c.amount
                FROM charges c JOIN payments p ON p.id = c.payment_id AND p.status = 'ACTIVE'
                WHERE c.payment_id IN (SELECT id FROM selected)
                UNION ALL
                SELECT cpc.payment_id, cpc.charge_id, cpc.amount
                FROM cancelled_payment_charges cpc
                JOIN payments p ON p.id = cpc.payment_id AND p.status = 'CANCELLED'
                WHERE cpc.payment_id IN (SELECT id FROM selected)
            ) linked
            JOIN charges c ON c.id = linked.charge_id
            JOIN members m ON m.id = c.member_id
            JOIN people person ON person.id = m.person_id
            """;

    private final NamedParameterJdbcTemplate jdbc;

    PaymentQueryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Item> find(PaymentSearch filter, boolean paginated) {
        Query query = query(filter);
        String sql = query.cte() + ROWS.formatted("SELECT * FROM filtered") + ORDER;
        if (paginated) {
            sql += " LIMIT :size OFFSET :offset";
            query.params().addValue("size", filter.size())
                    .addValue("offset", (long) filter.page() * filter.size());
        }
        List<Item> items = jdbc.query(sql, query.params(), (rs, row) -> item(rs));
        if (items.isEmpty()) {
            return items;
        }

        Map<Long, List<Member>> members = new LinkedHashMap<>();
        String memberSql = """
                SELECT DISTINCT payment_id, member_id, member_number, member_name
                FROM (%s) covered ORDER BY member_name, member_id
                """.formatted(COVERED);
        jdbc.query(memberSql, new MapSqlParameterSource("ids",
                new SqlArrayValue("bigint", items.stream().map(Item::id).toArray())), rs -> {
            members.computeIfAbsent(rs.getLong("payment_id"), ignored -> new ArrayList<>()).add(member(rs));
        });
        return items.stream().map(item -> withMembers(item, members.getOrDefault(item.id(), List.of()))).toList();
    }

    Detail detail(long id) {
        Map<String, Long> params = Map.of("id", id);
        String sql = ROWS.formatted(BASE.formatted("false", "false", "false") + " AND p.id = :id");
        List<Item> items = jdbc.query(sql, params, (rs, row) -> item(rs));
        if (items.isEmpty()) {
            return null;
        }
        List<Charge> charges = jdbc.query(COVERED + " ORDER BY member_name, member_id, c.id",
                new MapSqlParameterSource("ids", new SqlArrayValue("bigint", id)),
                (rs, row) -> new Charge(rs.getLong("id"), member(rs),
                        rs.getString("description"), rs.getBigDecimal("amount")));
        List<Check> checks = jdbc.query("""
                SELECT check_number, bank_name, amount FROM checks WHERE payment_id = :id ORDER BY id
                """, params, (rs, row) -> new Check(rs.getString("check_number"), rs.getString("bank_name"),
                rs.getBigDecimal("amount")));
        Item item = withMembers(items.getFirst(), charges.stream().map(Charge::member).distinct().toList());
        Integer payerMemberId = item.payer() == null ? null : jdbc.query("""
                SELECT id FROM members WHERE person_id = :personId
                """, Map.of("personId", item.payer().id()), (rs, row) -> rs.getInt("id")).stream()
                .findFirst().orElse(null);
        return new Detail(item, charges, checks, payerMemberId);
    }

    Summary summarize(PaymentSearch filter) {
        Query query = query(filter);
        List<SumRow> rows = jdbc.query(query.cte() + """
                SELECT pm.id AS method_id, pm.name AS method_name, fa.id AS account_id, fa.name AS account_name,
                       count(*) AS payments,
                       count(*) FILTER (WHERE p.status = 'ACTIVE') AS active,
                       coalesce(sum(p.total_amount) FILTER (WHERE p.status = 'ACTIVE'), 0) AS amount
                FROM filtered p
                JOIN payment_methods pm ON pm.id = p.payment_method_id
                JOIN financial_accounts fa ON fa.id = p.financial_account_id
                GROUP BY GROUPING SETS ((pm.id, pm.name), (fa.id, fa.name), ())
                ORDER BY pm.name, pm.id, fa.name, fa.id
                """, query.params(), (rs, row) -> new SumRow(
                named(rs, "method_id", "method_name"), named(rs, "account_id", "account_name"),
                rs.getLong("payments"), rs.getLong("active"), rs.getBigDecimal("amount")));
        List<Breakdown> methods = new ArrayList<>();
        List<Breakdown> accounts = new ArrayList<>();
        long count = 0;
        BigDecimal amount = BigDecimal.ZERO;
        for (SumRow row : rows) {
            if (row.method() == null && row.account() == null) {
                count = row.count();
                amount = row.amount();
            } else if (row.active() > 0) {
                NamedReference reference = row.method() == null ? row.account() : row.method();
                List<Breakdown> group = row.method() == null ? accounts : methods;
                group.add(new Breakdown(reference.id(), reference.name(), row.amount()));
            }
        }
        return new Summary(count, new Totals(amount, methods, accounts));
    }

    List<String> methodNames(List<Integer> ids) {
        return names("SELECT name FROM payment_methods WHERE id IN (:ids) ORDER BY name", ids);
    }

    List<String> accountNames(List<Integer> ids) {
        return names("SELECT name FROM financial_accounts WHERE id IN (:ids) ORDER BY name", ids);
    }

    private List<String> names(String sql, List<Integer> ids) {
        return ids.isEmpty() ? List.of() : jdbc.queryForList(sql, Map.of("ids", ids), String.class);
    }

    private static Query query(PaymentSearch filter) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        StringBuilder cte = new StringBuilder("WITH ");
        String base = BASE.formatted("false", "false", "false");
        if (filter.search() != null) {
            cte.append(matchingPeople(filter.search(), params));
            params.addValue("receipt", filter.search());
            String receipt = "upper(p.receipt_number) = upper(:receipt)";
            if (filter.search().matches("[0-9]+")) {
                receipt += " OR ltrim(substring(p.receipt_number from '[0-9]+$'), '0') = ltrim(:receipt, '0')";
            }
            base = BASE.formatted("p.payer_person_id IN (SELECT id FROM matching_people)",
                    MATCHED_CHARGES, "(" + receipt + ")");
        }
        cte.append("candidates AS (").append(base);
        filter(cte, params, " AND p.paid_on >= :from", "from", filter.from());
        filter(cte, params, " AND p.paid_on <= :to", "to", filter.to());
        filter(cte, params, " AND p.status = CAST(:status AS record_status)", "status",
                filter.status() == null ? null : filter.status().name());
        filter(cte, params, " AND p.payment_method_id IN (:methods)", "methods",
                filter.paymentMethodIds().isEmpty() ? null : filter.paymentMethodIds());
        filter(cte, params, " AND p.financial_account_id IN (:accounts)", "accounts",
                filter.financialAccountIds().isEmpty() ? null : filter.financialAccountIds());
        cte.append("), filtered AS (SELECT * FROM candidates");
        if (filter.search() != null) {
            cte.append(" WHERE matched_payer OR matched_charges OR matched_receipt");
        }
        return new Query(cte.append(") ").toString(), params);
    }

    private static String matchingPeople(String search, MapSqlParameterSource params) {
        StringBuilder sql = new StringBuilder("matching_people AS (SELECT id FROM people WHERE true");
        int index = 0;
        for (String term : search.split("\\s+")) {
            String key = "term" + index++;
            String escaped = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
            String document = escaped.replace(".", "").replace("-", "");
            params.addValue(key, "%" + escaped + "%");
            params.addValue(key + "Doc", "%" + (document.isEmpty() ? escaped : document) + "%");
            sql.append(" AND (").append(NORMALIZE.formatted("first_name")).append(" LIKE ")
                    .append(NORMALIZE.formatted(":" + key))
                    .append(" OR ").append(NORMALIZE.formatted("last_name")).append(" LIKE ")
                    .append(NORMALIZE.formatted(":" + key))
                    .append(" OR lower(translate(document_number, '.-', '')) LIKE lower(:")
                    .append(key).append("Doc))");
        }
        return sql.append("), ").toString();
    }

    private static void filter(StringBuilder sql, MapSqlParameterSource params, String condition,
                               String parameter, Object value) {
        if (value != null) {
            sql.append(condition);
            params.addValue(parameter, value);
        }
    }

    private static Item item(ResultSet rs) throws SQLException {
        Status status = Status.valueOf(rs.getString("status"));
        Cancellation cancellation = status == Status.ACTIVE ? null : new Cancellation(
                rs.getObject("cancelled_on", LocalDate.class), rs.getString("cancelled_reason"),
                named(rs, "cancelled_by_user_id", "canceller_name"));
        boolean payer = rs.getBoolean("matched_payer");
        boolean charges = rs.getBoolean("matched_charges");
        Match match = payer ? (charges ? Match.BOTH : Match.PAYER) : (charges ? Match.CHARGES : null);
        return new Item(rs.getLong("id"), rs.getString("receipt_number"), rs.getObject("paid_on", LocalDate.class),
                rs.getBigDecimal("total_amount"), status, named(rs, "payer_person_id", "payer_name"),
                named(rs, "payment_method_id", "method_name"), named(rs, "financial_account_id", "account_name"),
                List.of(), match, cancellation);
    }

    private static Item withMembers(Item item, List<Member> members) {
        return new Item(item.id(), item.receiptNumber(), item.paidOn(), item.total(), item.status(), item.payer(),
                item.paymentMethod(), item.financialAccount(), members, item.matchedBy(), item.cancellation());
    }

    private static NamedReference named(ResultSet rs, String id, String name) throws SQLException {
        Integer value = rs.getObject(id, Integer.class);
        return value == null ? null : new NamedReference(value, rs.getString(name));
    }

    private static Member member(ResultSet rs) throws SQLException {
        return new Member(rs.getInt("member_id"), rs.getInt("member_number"), rs.getString("member_name"));
    }

    record Summary(long count, Totals totals) {}
    private record SumRow(NamedReference method, NamedReference account, long count, long active, BigDecimal amount) {}
    private record Query(String cte, MapSqlParameterSource params) {}
}
