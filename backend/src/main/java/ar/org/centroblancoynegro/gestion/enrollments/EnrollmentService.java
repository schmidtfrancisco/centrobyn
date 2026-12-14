package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentDtos.MemberEnrollmentResponse;
import ar.org.centroblancoynegro.gestion.members.MemberRepository;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * Las actividades de un socio (US-31): sus inscripciones vigentes y, si se
 * piden, también las cerradas. Un socio dado de baja se consulta igual.
 */
@Service
public class EnrollmentService {

    private final MemberRepository members;
    private final EnrollmentQueryRepository queries;
    private final Clock clock;

    public EnrollmentService(MemberRepository members, EnrollmentQueryRepository queries, Clock clock) {
        this.members = members;
        this.queries = queries;
        this.clock = clock;
    }

    /** Vigente o cerrada se decide con la fecha de hoy en la zona del club. */
    @Transactional(readOnly = true)
    public List<MemberEnrollmentResponse> listForMember(Integer memberId, boolean includeClosed) {
        if (!members.existsById(memberId)) {
            throw new ApiException(ApiProblem.of(404, "El socio no existe", "MEMBER_NOT_FOUND"));
        }
        return queries.findByMember(memberId, includeClosed, LocalDate.now(clock));
    }
}
