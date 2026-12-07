package ar.org.centroblancoynegro.gestion.disciplines;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface DisciplineRepository extends JpaRepository<Discipline, Integer> {

    /** Todas, activas e inactivas, con su cuenta sugerida. */
    @EntityGraph(attributePaths = "incomeAccount")
    List<Discipline> findAllBy();

    /** Activas o inactivas, sin distinguir mayúsculas. */
    List<Discipline> findByCodeIgnoreCase(String code);

    /** Activas o inactivas, sin distinguir mayúsculas (igual que el índice único). */
    List<Discipline> findByNameIgnoreCase(String name);

    /** La disciplina bloqueada hasta el final de la transacción: nadie la desactiva ni le toca los grupos. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Discipline d WHERE d.id = :id")
    Optional<Discipline> findByIdForUpdate(Integer id);
}
