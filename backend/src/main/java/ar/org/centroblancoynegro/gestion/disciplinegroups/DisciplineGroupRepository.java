package ar.org.centroblancoynegro.gestion.disciplinegroups;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface DisciplineGroupRepository extends JpaRepository<DisciplineGroup, Integer> {

    /** El grupo bloqueado hasta el final de la transacción: dos ediciones a la vez no se mezclan. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT g FROM DisciplineGroup g WHERE g.id = :id")
    Optional<DisciplineGroup> findByIdForUpdate(Integer id);

    /** Los de la disciplina con ese nombre, activos o inactivos, sin distinguir mayúsculas. */
    List<DisciplineGroup> findByDisciplineIdAndNameIgnoreCase(Integer disciplineId, String name);
}
