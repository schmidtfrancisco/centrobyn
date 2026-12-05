package ar.org.centroblancoynegro.gestion.billableconcepts;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

/** Lecturas del catálogo de conceptos cobrables. */
@Repository
public class BillableConceptQueryRepository {

    /** Activos primero y, dentro de cada grupo, por nombre. Precio vigente: el último que no sea posterior a hoy. */
    private static final String OTHER_CONCEPTS = """
            SELECT bc.id, bc.code, bc.name, bc.is_active,
                   (SELECT cp.amount FROM concept_prices cp
                    WHERE cp.concept_id = bc.id AND cp.valid_from <= ?
                    ORDER BY cp.valid_from DESC LIMIT 1) AS amount
            FROM billable_concepts bc
            WHERE bc.charge_type = 'OTHER'
            ORDER BY bc.is_active DESC, lower(bc.name), bc.id
            """;

    private final JdbcTemplate jdbc;

    public BillableConceptQueryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<ConceptResponse> findOther(LocalDate today) {
        return jdbc.query(OTHER_CONCEPTS, (rs, row) -> new ConceptResponse(
                rs.getInt("id"),
                rs.getString("code"),
                rs.getString("name"),
                rs.getBoolean("is_active"),
                rs.getBigDecimal("amount")), Date.valueOf(today));
    }

    /** @param currentPrice precio vigente hoy; {@code null} si no tiene */
    public record ConceptResponse(Integer id, String code, String name,
                                  @JsonProperty("isActive") boolean isActive, BigDecimal currentPrice) {
    }
}
