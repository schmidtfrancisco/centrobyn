package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.familygroups.FamilyGroup;
import ar.org.centroblancoynegro.gestion.membercategories.MemberCategory;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.MemberProfileResponse;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.ProfileCategory;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.ProfileFamilyGroup;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.ProfileGroupMember;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.ProfilePerson;
import ar.org.centroblancoynegro.gestion.people.Person;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;

/** Ficha del socio (US-3): solo lectura. */
@Service
public class MemberProfileService {

    private final MemberRepository members;
    private final Clock clock;

    public MemberProfileService(MemberRepository members, Clock clock) {
        this.members = members;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MemberProfileResponse profile(Integer id) {
        Member member = members.findProfileById(id).orElseThrow(() -> new ApiException(
                ApiProblem.of(404, "El socio no existe", "MEMBER_NOT_FOUND")));
        Person person = member.getPerson();
        MemberCategory category = member.getCategory();
        return new MemberProfileResponse(
                member.getId(),
                member.getMemberNumber(),
                member.getStatus(),
                member.getJoinedOn(),
                member.getLeftOn(),
                MemberRegistrationService.isMinor(person.getBirthDate(), LocalDate.now(clock)),
                new ProfilePerson(person.getId(), person.getFirstName(), person.getLastName(),
                        person.getDocumentType(), person.getDocumentNumber(), person.getBirthDate(),
                        person.getEmail(), person.getPhone(), person.getAddress()),
                new ProfileCategory(category.getId(), category.getName(), category.isActive()),
                familyGroup(member));
    }

    private ProfileFamilyGroup familyGroup(Member member) {
        FamilyGroup group = member.getFamilyGroup();
        if (group == null) {
            return null;
        }
        return new ProfileFamilyGroup(group.getId(), group.getName(),
                members.findOthersInFamilyGroup(group.getId(), member.getId()).stream()
                        .map(MemberProfileService::toGroupMember)
                        .toList());
    }

    private static ProfileGroupMember toGroupMember(Member member) {
        Person person = member.getPerson();
        return new ProfileGroupMember(member.getId(), member.getMemberNumber(), person.getFirstName(),
                person.getLastName(), person.getDocumentNumber(), member.getStatus());
    }
}
