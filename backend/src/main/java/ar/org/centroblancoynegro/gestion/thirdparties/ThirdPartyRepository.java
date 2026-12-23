package ar.org.centroblancoynegro.gestion.thirdparties;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface ThirdPartyRepository extends JpaRepository<ThirdParty, Integer> {

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT t FROM ThirdParty t WHERE t.id = :id")
    Optional<ThirdParty> findByIdForShare(Integer id);

    /** Activo o inactivo. Usa el índice único parcial del CUIT. */
    Optional<ThirdParty> findByTaxId(String taxId);

    /** Activo o inactivo. Usa el índice único parcial de la persona. */
    Optional<ThirdParty> findByPersonId(Integer personId);
}
