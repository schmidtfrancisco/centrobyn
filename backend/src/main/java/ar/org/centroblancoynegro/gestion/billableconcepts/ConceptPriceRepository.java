package ar.org.centroblancoynegro.gestion.billableconcepts;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
class ConceptPriceRepository {

    private static final String SELECT = """
            SELECT id, amount, valid_from, created_at
            FROM concept_prices WHERE concept_id = ?
            """;

    private static final RowMapper<Price> PRICE = (rs, row) -> new Price(
            rs.getInt("id"), rs.getBigDecimal("amount"),
            rs.getObject("valid_from", LocalDate.class), rs.getObject("created_at", OffsetDateTime.class));

    private final JdbcTemplate jdbc;

    ConceptPriceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Price> history(int conceptId) {
        return jdbc.query(SELECT + " ORDER BY valid_from DESC", PRICE, conceptId);
    }

    Optional<Price> find(int conceptId, int priceId) {
        return jdbc.query(SELECT + " AND id = ?", PRICE, conceptId, priceId).stream().findFirst();
    }

    Optional<Price> onDate(int conceptId, LocalDate date) {
        return jdbc.query(SELECT + " AND valid_from = ?", PRICE, conceptId, date).stream().findFirst();
    }

    Optional<Integer> currentId(int conceptId, LocalDate date) {
        return jdbc.query("""
                SELECT id FROM concept_prices WHERE concept_id = ? AND valid_from <= ?
                ORDER BY valid_from DESC LIMIT 1
                """, (rs, row) -> rs.getInt("id"), conceptId, date).stream().findFirst();
    }

    Price insert(int conceptId, BigDecimal amount, LocalDate date, OffsetDateTime now) {
        return jdbc.queryForObject("""
                INSERT INTO concept_prices (concept_id, amount, valid_from, created_at)
                VALUES (?, ?, ?, ?) RETURNING id, amount, valid_from, created_at
                """, PRICE, conceptId, amount, date, now);
    }

    Price update(int conceptId, int priceId, BigDecimal amount, LocalDate date) {
        return jdbc.queryForObject("""
                UPDATE concept_prices SET amount = ?, valid_from = ? WHERE concept_id = ? AND id = ?
                RETURNING id, amount, valid_from, created_at
                """, PRICE, amount, date, conceptId, priceId);
    }

    void delete(int conceptId, int priceId) {
        jdbc.update("DELETE FROM concept_prices WHERE concept_id = ? AND id = ?", conceptId, priceId);
    }

    record Price(int id, BigDecimal amount, LocalDate validFrom, OffsetDateTime createdAt) {}
}
