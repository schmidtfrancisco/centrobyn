package ar.org.centroblancoynegro.gestion.disciplines;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.Map;

/** Cuántos grupos tiene cada disciplina, activos e inactivos. */
@Repository
public class DisciplineGroupCountRepository {

    private final JdbcTemplate jdbc;

    public DisciplineGroupCountRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Por id de disciplina; solo las que tienen algún grupo. */
    public Map<Integer, Long> countAll() {
        Map<Integer, Long> result = new HashMap<>();
        jdbc.query("SELECT discipline_id, COUNT(*) AS groups_count FROM discipline_groups GROUP BY discipline_id",
                rs -> {
                    result.put(rs.getInt("discipline_id"), rs.getLong("groups_count"));
                });
        return result;
    }

    public long count(Integer disciplineId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM discipline_groups WHERE discipline_id = ?",
                Long.class, disciplineId);
    }
}
