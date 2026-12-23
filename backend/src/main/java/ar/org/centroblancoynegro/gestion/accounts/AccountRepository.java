package ar.org.centroblancoynegro.gestion.accounts;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, Integer> {

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT a FROM Account a WHERE a.id = :id")
    Optional<Account> findByIdForShare(Integer id);

    List<Account> findAllByOrderByNumberCodeAsc();

    Optional<Account> findByNumberCode(String numberCode);

    Optional<Account> findByCode(String code);

    /** Hijas activas o inactivas. */
    boolean existsByParentId(Integer parentId);
}
