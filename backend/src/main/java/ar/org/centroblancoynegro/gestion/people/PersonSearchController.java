package ar.org.centroblancoynegro.gestion.people;

import ar.org.centroblancoynegro.gestion.people.PeopleDtos.PersonSearchResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Buscador de personas (US-1, también lo usan otras historias). Lo puede usar
 * cualquier usuario con sesión.
 */
@RestController
@RequestMapping(PersonSearchController.PATH)
public class PersonSearchController {

    public static final String PATH = "/api/people";

    private final PersonSearchRepository people;

    public PersonSearchController(PersonSearchRepository people) {
        this.people = people;
    }

    /**
     * Con {@code q}: por nombre, apellido o número de documento, hasta 20,
     * ordenados por apellido y nombre. Con {@code email}: coincidencia exacta
     * sin distinguir mayúsculas. Sin texto, no hay resultados.
     */
    @GetMapping("/search")
    public List<PersonSearchResult> search(@RequestParam(required = false) String q,
                                           @RequestParam(required = false) String email) {
        if (email != null && !email.isBlank()) {
            return people.findByEmail(email);
        }
        if (q != null && !q.isBlank()) {
            return people.search(q);
        }
        return List.of();
    }
}
