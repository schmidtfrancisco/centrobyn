package ar.org.centroblancoynegro.gestion.teachers;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface TeacherRepository extends JpaRepository<Teacher, Integer> {

    /**
     * El profesor bloqueado hasta el final de la transacción: una edición, una
     * desactivación y una asignación a un grupo no se pisan entre sí.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Teacher t JOIN FETCH t.person WHERE t.id = :id")
    Optional<Teacher> findByIdForUpdate(Integer id);

    /** Usa la restricción única de {@code person_id}. */
    Optional<Teacher> findByPersonId(Integer personId);
}
