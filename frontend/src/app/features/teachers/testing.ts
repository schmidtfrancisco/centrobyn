import { PersonResult } from '../members/members.service';
import { TeacherProfile } from './teachers.service';

/** Persona del buscador: socia activa y responsable de un socio, que todavía no es profesor. */
export function personResult(overrides: Partial<PersonResult> = {}): PersonResult {
  return {
    id: 30,
    firstName: 'Silvina Andrea',
    lastName: 'Garay',
    documentType: 'DNI',
    documentNumber: '29105882',
    birthDate: '1982-07-19',
    email: 'silvina.garay@correo.com.ar',
    phone: null,
    address: null,
    member: { id: 12, memberNumber: 1290, status: 'ACTIVE' },
    isTeacher: false,
    isGuardian: true,
    thirdParty: null,
    isCollector: false,
    user: null,
    ...overrides,
  };
}

/** Ficha de un profesor recién creado a partir de esa persona. */
export function createdTeacher(overrides: Partial<TeacherProfile> = {}): TeacherProfile {
  const person = personResult();
  return {
    id: 9,
    isActive: true,
    hiredOn: null,
    notes: null,
    person: {
      id: person.id,
      firstName: person.firstName,
      lastName: person.lastName,
      documentType: person.documentType,
      documentNumber: person.documentNumber,
      birthDate: person.birthDate,
      email: person.email,
      phone: person.phone,
      address: person.address,
    },
    thirdParty: null,
    otherRoles: ['MEMBER', 'GUARDIAN'],
    ...overrides,
  };
}
