package ar.org.centroblancoynegro.gestion.people;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PersonRepository extends JpaRepository<Person, Integer> {

    /** Usa el índice único parcial de tipo + número de documento. */
    Optional<Person> findByDocumentTypeAndDocumentNumber(DocumentType documentType, String documentNumber);

    /** La primera persona registrada con ese mail, sin distinguir mayúsculas: el mail puede repetirse. */
    Optional<Person> findFirstByEmailIgnoreCaseOrderByIdAsc(String email);
}
