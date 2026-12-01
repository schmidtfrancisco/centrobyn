package ar.org.centroblancoynegro.gestion.accounts;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, Integer> {

    List<Account> findAllByOrderByNumberCodeAsc();

    Optional<Account> findByNumberCode(String numberCode);

    Optional<Account> findByCode(String code);

    /** Hijas activas o inactivas. */
    boolean existsByParentId(Integer parentId);
}
