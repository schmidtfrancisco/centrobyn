import { Guardian } from './guardians.service';
import { MemberProfile, PersonResult } from './members.service';

/** Socio menor: Sosa Bianchi, Rodrigo Emanuel. */
export function minorMember(overrides: Partial<MemberProfile> = {}): MemberProfile {
  return {
    id: 5,
    memberNumber: 1180,
    status: 'ACTIVE',
    joinedOn: '2020-03-01',
    leftOn: null,
    isMinor: true,
    person: {
      id: 50,
      firstName: 'Rodrigo Emanuel',
      lastName: 'Sosa Bianchi',
      documentType: 'DNI',
      documentNumber: '48312905',
      birthDate: '2014-05-05',
      email: null,
      phone: null,
      address: null,
    },
    category: { id: 1, name: 'Infantil', isActive: true },
    familyGroup: null,
    ...overrides,
  };
}

/** La madre, primaria: socia y responsable también de la hermana. */
export function mother(overrides: Partial<Guardian> = {}): Guardian {
  return {
    id: 11,
    relationship: 'Madre',
    isPrimary: true,
    person: {
      id: 60,
      firstName: 'Gabriela Noemí',
      lastName: 'Bianchi',
      documentType: 'DNI',
      documentNumber: '27631044',
      birthDate: '1980-03-03',
      email: 'gabriela.bianchi@correo.com.ar',
      phone: '351 602-7734',
      address: null,
    },
    otherRoles: ['MEMBER'],
    guardianOf: [
      { memberId: 8, firstName: 'Lucía Belén', lastName: 'Sosa Bianchi' },
      { memberId: 5, firstName: 'Rodrigo Emanuel', lastName: 'Sosa Bianchi' },
    ],
    ...overrides,
  };
}

/** El padre, secundario, sin otros roles. */
export function father(overrides: Partial<Guardian> = {}): Guardian {
  return {
    id: 12,
    relationship: 'Padre',
    isPrimary: false,
    person: {
      id: 61,
      firstName: 'Marcelo Fabián',
      lastName: 'Sosa',
      documentType: 'DNI',
      documentNumber: '26334871',
      birthDate: '1978-01-01',
      email: 'marcelo.sosa@correo.com.ar',
      phone: '351 415-2280',
      address: null,
    },
    otherRoles: [],
    guardianOf: [{ memberId: 5, firstName: 'Rodrigo Emanuel', lastName: 'Sosa Bianchi' }],
    ...overrides,
  };
}

/** Persona del buscador: adulta, socia y responsable de otro socio. */
export function searchResult(overrides: Partial<PersonResult> = {}): PersonResult {
  return {
    id: 70,
    firstName: 'Norma Beatriz',
    lastName: 'Sosa',
    documentType: 'DNI',
    documentNumber: '14551209',
    birthDate: '1955-02-02',
    email: 'norma.sosa@correo.com.ar',
    phone: '351 111-2222',
    address: null,
    member: { id: 20, memberNumber: 300, status: 'ACTIVE' },
    isTeacher: false,
    isGuardian: true,
    thirdParty: null,
    isCollector: false,
    user: null,
    ...overrides,
  };
}
