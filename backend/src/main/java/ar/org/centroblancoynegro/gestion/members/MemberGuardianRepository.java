package ar.org.centroblancoynegro.gestion.members;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface MemberGuardianRepository extends JpaRepository<MemberGuardian, Integer> {

    /** Los responsables del socio con su persona: primero el primario, después por orden de vínculo. */
    @Query("""
            select g from MemberGuardian g join fetch g.guardian
            where g.member.id = :memberId
            order by g.primary desc, g.id
            """)
    List<MemberGuardian> findByMemberIdWithPerson(Integer memberId);

    /** El vínculo, solo si es de ese socio. */
    @Query("select g from MemberGuardian g join fetch g.guardian where g.id = :id and g.member.id = :memberId")
    Optional<MemberGuardian> findByIdAndMemberId(Integer id, Integer memberId);

    /** Usa la restricción única de socio + persona. */
    boolean existsByMemberIdAndGuardianId(Integer memberId, Integer guardianPersonId);
}
