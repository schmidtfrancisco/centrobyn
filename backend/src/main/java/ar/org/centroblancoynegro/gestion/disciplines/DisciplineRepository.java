package ar.org.centroblancoynegro.gestion.disciplines;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DisciplineRepository extends JpaRepository<Discipline, Integer> {

    /** Todas, activas e inactivas, con su cuenta sugerida. */
    @EntityGraph(attributePaths = "incomeAccount")
    List<Discipline> findAllBy();

    /** Activas o inactivas, sin distinguir mayúsculas. */
    List<Discipline> findByCodeIgnoreCase(String code);

    /** Activas o inactivas, sin distinguir mayúsculas (igual que el índice único). */
    List<Discipline> findByNameIgnoreCase(String name);
}
