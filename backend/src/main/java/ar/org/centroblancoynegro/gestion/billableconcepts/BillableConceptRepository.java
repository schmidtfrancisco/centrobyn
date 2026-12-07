package ar.org.centroblancoynegro.gestion.billableconcepts;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface BillableConceptRepository extends JpaRepository<BillableConcept, Integer> {

    /** De qué grupo y categoría es. Nunca cambia, así que se puede leer antes de bloquear nada. */
    @Query("""
            SELECT c.disciplineGroup.id AS groupId, c.memberCategory.id AS categoryId
            FROM BillableConcept c WHERE c.id = :id
            """)
    Optional<Scope> findScope(Integer id);

    /** El concepto bloqueado hasta el final de la transacción. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM BillableConcept c WHERE c.id = :id")
    Optional<BillableConcept> findByIdForUpdate(Integer id);

    /** Activos o inactivos, sin distinguir mayúsculas. */
    List<BillableConcept> findByCodeIgnoreCase(String code);

    /** Los activos del grupo, incluidas sus tarifas por categoría. */
    List<BillableConcept> findByDisciplineGroupIdAndActiveTrue(Integer groupId);

    /** Los de cuota societaria activos de la categoría: sin las tarifas que tenga en los grupos. */
    List<BillableConcept> findByMemberCategoryIdAndDisciplineGroupIsNullAndActiveTrue(Integer categoryId);

    interface Scope {

        /** {@code null} si no es de un grupo. */
        Integer getGroupId();

        /** {@code null} si no es de una categoría. */
        Integer getCategoryId();
    }
}
