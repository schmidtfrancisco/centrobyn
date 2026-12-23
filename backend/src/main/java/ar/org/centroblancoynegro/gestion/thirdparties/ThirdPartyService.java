package ar.org.centroblancoynegro.gestion.thirdparties;

import ar.org.centroblancoynegro.gestion.people.Person;
import ar.org.centroblancoynegro.gestion.people.PersonRepository;
import ar.org.centroblancoynegro.gestion.thirdparties.ThirdPartyDtos.ThirdPartyPage;
import ar.org.centroblancoynegro.gestion.thirdparties.ThirdPartyDtos.ThirdPartyRequest;
import ar.org.centroblancoynegro.gestion.thirdparties.ThirdPartyDtos.ThirdPartyResponse;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Administración de los terceros (US-64).
 *
 * <p>Editar, desactivar o desvincular un tercero no toca a la persona ni sus
 * roles, ni los movimientos registrados a su nombre. No hay baja física.
 */
@Service
public class ThirdPartyService {

    public static final int DEFAULT_PAGE_SIZE = 25;
    private static final Set<Integer> PAGE_SIZES = Set.of(25, 50, 100);

    private static final int LEGAL_NAME_MAX = 120;
    private static final int EMAIL_MAX = 120;
    private static final int PHONE_MAX = 30;
    private static final int ADDRESS_MAX = 150;

    private final ThirdPartyRepository thirdParties;
    private final ThirdPartyQueryRepository queries;
    private final PersonRepository people;

    public ThirdPartyService(ThirdPartyRepository thirdParties, ThirdPartyQueryRepository queries,
                             PersonRepository people) {
        this.thirdParties = thirdParties;
        this.queries = queries;
        this.people = people;
    }

    /** Activos e inactivos, por razón social, de a 25, 50 o 100. */
    @Transactional(readOnly = true)
    public ThirdPartyPage find(String search, int page, int size, boolean activeOnly) {
        List<String> fields = new ArrayList<>();
        if (page < 0) {
            fields.add("page");
        }
        if (!PAGE_SIZES.contains(size)) {
            fields.add("size");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
        return new ThirdPartyPage(queries.find(search, page, size, activeOnly), page, size,
                queries.count(search, activeOnly));
    }

    @Transactional(readOnly = true)
    public ThirdPartyResponse findById(Integer id) {
        return ThirdPartyResponse.of(find(id));
    }

    @Transactional
    public ThirdPartyResponse create(ThirdPartyRequest request) {
        ThirdParty.Data data = validate(request);
        checkTaxIdIsFree(data.taxId(), null);
        checkPersonIsFree(data.person(), null);
        return ThirdPartyResponse.of(thirdParties.save(new ThirdParty(data)));
    }

    @Transactional
    public ThirdPartyResponse update(Integer id, ThirdPartyRequest request) {
        ThirdParty thirdParty = find(id);
        ThirdParty.Data data = validate(request);
        checkTaxIdIsFree(data.taxId(), id);
        checkPersonIsFree(data.person(), id);
        thirdParty.update(data);
        return ThirdPartyResponse.of(thirdParty);
    }

    /** Desactivar uno inactivo no hace nada. */
    @Transactional
    public void deactivate(Integer id) {
        find(id).deactivate();
    }

    /** Reactivar uno activo no hace nada. */
    @Transactional
    public void reactivate(Integer id) {
        find(id).reactivate();
    }

    // ---- Validaciones --------------------------------------------------------

    private ThirdParty.Data validate(ThirdPartyRequest request) {
        String legalName = clean(request.legalName());
        String taxId = clean(request.taxId());
        String email = clean(request.email());
        String phone = clean(request.phone());
        String address = clean(request.address());
        String notes = clean(request.notes());

        List<String> fields = new ArrayList<>();
        if (legalName == null || legalName.length() > LEGAL_NAME_MAX) {
            fields.add("legalName");
        }
        if (taxId != null) {
            taxId = taxId.replace("-", "");
            if (!taxId.matches("\\d{11}")) {
                fields.add("taxId");
            }
        }
        Person person = null;
        if (request.personId() != null) {
            person = people.findById(request.personId()).orElse(null);
            if (person == null) {
                fields.add("personId");
            }
        } else {
            // Con persona, el contacto propio se ignora: no se valida.
            if (email != null && email.length() > EMAIL_MAX) {
                fields.add("email");
            }
            if (phone != null && phone.length() > PHONE_MAX) {
                fields.add("phone");
            }
            if (address != null && address.length() > ADDRESS_MAX) {
                fields.add("address");
            }
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
        return new ThirdParty.Data(legalName, taxId, person, email, phone, address, notes);
    }

    /** El CUIT es único entre todos los terceros, activos o inactivos. Sin CUIT no choca. */
    private void checkTaxIdIsFree(String taxId, Integer ownId) {
        if (taxId == null) {
            return;
        }
        thirdParties.findByTaxId(taxId)
                .filter(other -> !Objects.equals(other.getId(), ownId))
                .ifPresent(other -> {
                    throw conflict("Ya existe un tercero con ese CUIT", "DUPLICATE_TAX_ID", other);
                });
    }

    /** Una persona se vincula a un solo tercero, activo o inactivo. */
    private void checkPersonIsFree(Person person, Integer ownId) {
        if (person == null) {
            return;
        }
        thirdParties.findByPersonId(person.getId())
                .filter(other -> !Objects.equals(other.getId(), ownId))
                .ifPresent(other -> {
                    throw conflict("La persona ya está vinculada a otro tercero", "PERSON_ALREADY_LINKED", other);
                });
    }

    private static ApiException conflict(String title, String code, ThirdParty other) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("id", other.getId());
        details.put("legalName", other.getLegalName());
        return new ApiException(new ApiProblem(409, title, code, Map.of("thirdParty", details)));
    }

    private ThirdParty find(Integer id) {
        return thirdParties.findById(id).orElseThrow(() -> new ApiException(
                ApiProblem.of(404, "El tercero no existe", "THIRD_PARTY_NOT_FOUND")));
    }

    /** Sin espacios alrededor; vacío o solo espacios cuenta como faltante ({@code null}). */
    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
