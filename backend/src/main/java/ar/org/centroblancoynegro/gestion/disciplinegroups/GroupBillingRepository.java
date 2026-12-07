package ar.org.centroblancoynegro.gestion.disciplinegroups;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Lo que se crea junto con un grupo para poder cobrarlo: sus meses, sus tres
 * conceptos y el precio inicial. Después del alta, cada cosa se cambia en su
 * propia pantalla. Corre dentro de la transacción del alta: si algo falla, el
 * grupo tampoco queda creado.
 */
@Repository
public class GroupBillingRepository {

    private static final String FULL_MEMBER_NAME = "Socio pleno";
    private static final String HALF_MONTH_NAME = "Medio mes";

    private static final String INSERT_MONTH =
            "INSERT INTO group_billing_months (discipline_group_id, month) VALUES (?, ?)";

    private static final String INSERT_CONCEPT = """
            INSERT INTO billable_concepts
                (charge_type, discipline_group_id, name, member_category_id, is_default, is_active)
            VALUES ('ACTIVITY', ?, ?, ?, ?, true)
            RETURNING id
            """;

    private static final String INSERT_PRICE =
            "INSERT INTO concept_prices (concept_id, amount, valid_from) VALUES (?, ?, ?)";

    private final JdbcTemplate jdbc;

    public GroupBillingRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void createMonths(Integer groupId, List<Integer> months) {
        jdbc.batchUpdate(INSERT_MONTH, months.stream().map(month -> new Object[] {groupId, month}).toList());
    }

    /**
     * El general (por defecto y sin nombre propio), la tarifa de socio pleno y
     * la media cuota. Solo el general lleva precio.
     *
     * @param price {@code null}: el general también queda sin precio
     */
    public void createConcepts(Integer groupId, Integer fullMemberCategoryId, BigDecimal price, LocalDate validFrom) {
        Integer generalId = createConcept(groupId, null, null, true);
        createConcept(groupId, FULL_MEMBER_NAME, fullMemberCategoryId, false);
        createConcept(groupId, HALF_MONTH_NAME, null, false);
        if (price != null) {
            jdbc.update(INSERT_PRICE, generalId, price, validFrom);
        }
    }

    private Integer createConcept(Integer groupId, String name, Integer categoryId, boolean isDefault) {
        return jdbc.queryForObject(INSERT_CONCEPT, Integer.class, groupId, name, categoryId, isDefault);
    }
}
