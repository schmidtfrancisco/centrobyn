package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupController;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.EndGroupEnrollmentsRequest;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.EndGroupEnrollmentsResponse;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.GroupEnrollmentResponse;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Los inscriptos de un grupo (US-32). Solo secretaría y administrador, como
 * todo {@code /api/discipline-groups} ({@code SecurityConfig}).
 */
@RestController
@RequestMapping(GroupEnrollmentController.PATH)
public class GroupEnrollmentController {

    public static final String PATH = DisciplineGroupController.PATH + "/{groupId}/enrollments";

    private final EnrollmentService service;
    private final EnrollmentEndService endService;

    public GroupEnrollmentController(EnrollmentService service, EnrollmentEndService endService) {
        this.service = service;
        this.endService = endService;
    }

    /**
     * Sin {@code includeClosed}, solo las vigentes. Con {@code includeClosed}
     * sin valor o con {@code true}, también las cerradas.
     */
    @GetMapping
    public List<GroupEnrollmentResponse> list(@PathVariable Integer groupId,
                                              @RequestParam MultiValueMap<String, String> params) {
        return service.listForGroup(groupId, IncludeClosedParam.read(params));
    }

    @PostMapping("/end")
    public EndGroupEnrollmentsResponse end(@PathVariable Integer groupId,
                                           @RequestBody EndGroupEnrollmentsRequest request) {
        return endService.endGroup(groupId, request);
    }
}
