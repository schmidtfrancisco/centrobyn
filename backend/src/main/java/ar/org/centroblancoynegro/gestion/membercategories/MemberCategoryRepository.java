package ar.org.centroblancoynegro.gestion.membercategories;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface MemberCategoryRepository extends JpaRepository<MemberCategory, Integer> {

    /** Todas, activas e inactivas, con su cuenta de ingreso. */
    @EntityGraph(attributePaths = "incomeAccount")
    List<MemberCategory> findAllBy();

    /** Activas o inactivas, sin distinguir mayúsculas. */
    List<MemberCategory> findByCodeIgnoreCase(String code);

    /** Activas o inactivas, sin distinguir mayúsculas (igual que el índice único). */
    List<MemberCategory> findByNameIgnoreCase(String name);

    /** La categoría bloqueada hasta el final de la transacción: nadie la desactiva ni le toca los conceptos. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM MemberCategory c WHERE c.id = :id")
    Optional<MemberCategory> findByIdForUpdate(Integer id);
}
