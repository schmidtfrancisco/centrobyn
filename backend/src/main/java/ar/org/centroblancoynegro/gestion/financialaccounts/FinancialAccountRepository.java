package ar.org.centroblancoynegro.gestion.financialaccounts;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface FinancialAccountRepository extends JpaRepository<FinancialAccount, Integer> {

    /** Todas, activas e inactivas, con su cuenta del plan. */
    @EntityGraph(attributePaths = "account")
    List<FinancialAccount> findAllBy();

    /** Como va a seguir hasta el final de la transacción: mientras dura, nadie la desactiva. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT fa FROM FinancialAccount fa WHERE fa.id = :id")
    Optional<FinancialAccount> findByIdForShare(Integer id);

    /** Activa o inactiva. */
    Optional<FinancialAccount> findByCode(String code);
}
