import { PersonResult } from '../members/members.service';
import { User, UserPerson } from './users.service';

export function userPerson(overrides: Partial<UserPerson> = {}): UserPerson {
  return {
    id: 20,
    firstName: 'Carlos',
    lastName: 'Ibáñez',
    documentType: 'DNI',
    documentNumber: '25873106',
    member: { id: 5, memberNumber: 1173, status: 'ACTIVE' },
    isCollector: true,
    ...overrides,
  };
}

/** Usuario de prueba: activo, cobrador, que ya entró alguna vez. */
export function user(overrides: Partial<User> = {}): User {
  return {
    id: 2,
    email: 'carlos.ibanez@correo.com.ar',
    roles: ['COLLECTOR'],
    status: 'ACTIVE',
    lockedUntil: null,
    lastLoginAt: '2026-12-03T21:05:00Z',
    person: userPerson(),
    ...overrides,
  };
}

/** Persona del buscador, sin usuario ni rol de cobrador. */
export function person(overrides: Partial<PersonResult> = {}): PersonResult {
  return {
    id: 30,
    firstName: 'Lucía',
    lastName: 'Ferreyra',
    documentType: 'DNI',
    documentNumber: '38402915',
    birthDate: '1994-02-11',
    email: 'lucia.ferreyra@correo.com.ar',
    phone: null,
    address: null,
    member: { id: 9, memberNumber: 1291, status: 'ACTIVE' },
    isTeacher: false,
    isGuardian: false,
    thirdParty: null,
    isCollector: false,
    user: null,
    ...overrides,
  };
}
