package ar.org.centroblancoynegro.gestion.members;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Integer> {

    /** Activo o dado de baja: una persona es socia una sola vez. */
    Optional<Member> findByPersonId(Integer personId);

    /** Activo o dado de baja: los números no se reutilizan. */
    boolean existsByMemberNumber(Integer memberNumber);

    /** El número más alto registrado, contando los dados de baja; {@code null} si no hay socios. */
    @Query("select max(m.memberNumber) from Member m")
    Integer findMaxMemberNumber();

    /** El socio con todo lo que muestra su ficha, en una sola consulta. */
    @Query("""
            select m from Member m join fetch m.person join fetch m.category left join fetch m.familyGroup
            where m.id = :id
            """)
    Optional<Member> findProfileById(Integer id);

    /** Los otros socios del grupo, activos e inactivos, por apellido y nombre. */
    @Query("""
            select m from Member m join fetch m.person p
            where m.familyGroup.id = :familyGroupId and m.id <> :memberId
            order by p.lastName, p.firstName, m.memberNumber
            """)
    List<Member> findOthersInFamilyGroup(Integer familyGroupId, Integer memberId);

    /**
     * El socio con su persona, bloqueado hasta el final de la transacción: dos
     * cambios sobre sus responsables no se pisan (por ejemplo, dos desvinculaciones
     * que lo dejarían sin ninguno).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Member m join fetch m.person where m.id = :id")
    Optional<Member> findByIdForUpdate(Integer id);
}
