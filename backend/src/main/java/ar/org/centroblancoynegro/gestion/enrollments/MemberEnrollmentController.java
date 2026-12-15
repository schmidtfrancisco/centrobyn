package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.MemberEnrollmentResponse;
import ar.org.centroblancoynegro.gestion.members.MemberController;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Las actividades de un socio (US-31). Solo secretaría y administrador, como
 * todo {@code /api/members} ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(MemberEnrollmentController.PATH)
public class MemberEnrollmentController {

    public static final String PATH = MemberController.PATH + "/{memberId}/enrollments";

    private final EnrollmentService service;

    public MemberEnrollmentController(EnrollmentService service) {
        this.service = service;
    }

    /**
     * Sin {@code includeClosed}, solo las vigentes. Con {@code includeClosed}
     * sin valor o con {@code true}, también las cerradas.
     */
    @GetMapping
    public List<MemberEnrollmentResponse> list(@PathVariable Integer memberId,
                                               @RequestParam MultiValueMap<String, String> params) {
        return service.listForMember(memberId, IncludeClosedParam.read(params));
    }
}
