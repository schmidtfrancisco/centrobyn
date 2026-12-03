package ar.org.centroblancoynegro.gestion.membercategories;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MemberCategoryRepository extends JpaRepository<MemberCategory, Integer> {

    /** Todas, activas e inactivas, con su cuenta de ingreso. */
    @EntityGraph(attributePaths = "incomeAccount")
    List<MemberCategory> findAllBy();

    /** Activas o inactivas, sin distinguir mayúsculas. */
    List<MemberCategory> findByCodeIgnoreCase(String code);

    /** Activas o inactivas, sin distinguir mayúsculas (igual que el índice único). */
    List<MemberCategory> findByNameIgnoreCase(String name);
}
