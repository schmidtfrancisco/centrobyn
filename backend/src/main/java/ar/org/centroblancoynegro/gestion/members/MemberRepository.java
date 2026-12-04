package ar.org.centroblancoynegro.gestion.members;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Integer> {

    /** Activo o dado de baja: una persona es socia una sola vez. */
    Optional<Member> findByPersonId(Integer personId);

    /** Activo o dado de baja: los números no se reutilizan. */
    boolean existsByMemberNumber(Integer memberNumber);

    /** El número más alto registrado, contando los dados de baja; {@code null} si no hay socios. */
    @Query("select max(m.memberNumber) from Member m")
    Integer findMaxMemberNumber();
}
