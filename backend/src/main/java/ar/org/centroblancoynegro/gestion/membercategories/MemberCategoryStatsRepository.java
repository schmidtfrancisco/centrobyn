package ar.org.centroblancoynegro.gestion.membercategories;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * Lo que el listado de categorías muestra y no está en la categoría: su precio
 * vigente y cuántos socios activos tiene. Cada consulta recibe un conjunto de
 * categorías, para que el listado haga una sola consulta por dato.
 */
@Repository
public class MemberCategoryStatsRepository {

    /**
     * Importe del concepto de cuota por defecto de cada categoría con la
     * vigencia más reciente que no sea posterior a la fecha dada.
     */
    private static final String CURRENT_PRICES = """
            SELECT bc.member_category_id,
                   (SELECT cp.amount FROM concept_prices cp
                    WHERE cp.concept_id = bc.id AND cp.valid_from <= ?
                    ORDER BY cp.valid_from DESC
                    LIMIT 1) AS amount
            FROM billable_concepts bc
            WHERE bc.charge_type = 'MEMBERSHIP' AND bc.is_default AND bc.is_active
              AND bc.member_category_id = ANY (?)
            """;

    /** Solo los socios activos. */
    private static final String MEMBER_COUNTS = """
            SELECT m.member_category_id, COUNT(*) AS members
            FROM members m
            WHERE m.status = 'ACTIVE' AND m.member_category_id = ANY (?)
            GROUP BY m.member_category_id
            """;

    private final JdbcTemplate jdbc;

    public MemberCategoryStatsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Solo las categorías que tienen precio vigente. */
    public Map<Integer, BigDecimal> currentPrices(Collection<Integer> categoryIds, LocalDate today) {
        Map<Integer, BigDecimal> result = new HashMap<>();
        if (categoryIds.isEmpty()) {
            return result;
        }
        jdbc.query(CURRENT_PRICES, ps -> {
            ps.setDate(1, Date.valueOf(today));
            ps.setArray(2, ps.getConnection().createArrayOf("integer", categoryIds.toArray()));
        }, rs -> {
            BigDecimal amount = rs.getBigDecimal("amount");
            if (amount != null) {
                result.put(rs.getInt("member_category_id"), amount);
            }
        });
        return result;
    }

    /** Solo las categorías que tienen algún socio activo. */
    public Map<Integer, Long> memberCounts(Collection<Integer> categoryIds) {
        Map<Integer, Long> result = new HashMap<>();
        if (categoryIds.isEmpty()) {
            return result;
        }
        jdbc.query(MEMBER_COUNTS,
                ps -> ps.setArray(1, ps.getConnection().createArrayOf("integer", categoryIds.toArray())),
                rs -> {
                    result.put(rs.getInt("member_category_id"), rs.getLong("members"));
                });
        return result;
    }
}
