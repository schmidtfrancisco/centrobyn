package ar.org.centroblancoynegro.gestion.financialaccounts;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FinancialAccountRepository extends JpaRepository<FinancialAccount, Integer> {

    /** Todas, activas e inactivas, con su cuenta del plan. */
    @EntityGraph(attributePaths = "account")
    List<FinancialAccount> findAllBy();

    /** Activa o inactiva. */
    Optional<FinancialAccount> findByCode(String code);
}
