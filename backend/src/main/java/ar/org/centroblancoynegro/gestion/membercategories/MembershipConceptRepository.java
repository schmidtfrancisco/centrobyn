package ar.org.centroblancoynegro.gestion.membercategories;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * El concepto de cuota societaria de cada categoría. El resto de los conceptos
 * y sus precios son del módulo de cuotas.
 */
@Repository
public class MembershipConceptRepository {

    /** Activo, por defecto y sin nombre propio: se muestra con el nombre de la categoría. */
    private static final String CREATE_DEFAULT = """
            INSERT INTO billable_concepts (charge_type, member_category_id, is_default, is_active)
            VALUES ('MEMBERSHIP', ?, true, true)
            """;

    private final JdbcTemplate jdbc;

    public MembershipConceptRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Corre dentro de la transacción del alta: si falla, la categoría tampoco queda creada. */
    public void createDefault(Integer categoryId) {
        jdbc.update(CREATE_DEFAULT, categoryId);
    }
}
