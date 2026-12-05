package ar.org.centroblancoynegro.gestion.thirdparties;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ThirdPartyRepository extends JpaRepository<ThirdParty, Integer> {

    /** Activo o inactivo. Usa el índice único parcial del CUIT. */
    Optional<ThirdParty> findByTaxId(String taxId);

    /** Activo o inactivo. Usa el índice único parcial de la persona. */
    Optional<ThirdParty> findByPersonId(Integer personId);
}
