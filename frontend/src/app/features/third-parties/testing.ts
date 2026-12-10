import { PersonResult } from '../members/members.service';
import { LinkedPerson, ThirdParty, ThirdPartyListItem } from './third-parties.service';

/** Tercero de prueba del listado, activo y sin persona. */
export function listItem(overrides: Partial<ThirdPartyListItem> = {}): ThirdPartyListItem {
  return {
    id: 1,
    legalName: 'Ferretería Ríos',
    taxId: '30714523986',
    person: null,
    isActive: true,
    ...overrides,
  };
}

/** Tercero de prueba con todos sus datos, activo, con contacto propio. */
export function thirdParty(overrides: Partial<ThirdParty> = {}): ThirdParty {
  return {
    id: 1,
    legalName: 'Ferretería Ríos',
    taxId: '30714523986',
    email: 'contacto@ferreteriarios.com.ar',
    phone: '351 472-3310',
    address: 'Av. Colón 2240, Córdoba',
    notes: 'Entregan los martes.',
    isActive: true,
    person: null,
    ...overrides,
  };
}

export function linkedPerson(overrides: Partial<LinkedPerson> = {}): LinkedPerson {
  return {
    id: 7,
    firstName: 'Juan Carlos',
    lastName: 'Medina',
    documentType: 'DNI',
    documentNumber: '23456789',
    email: 'jc.medina@correo.com.ar',
    phone: '351 488-9021',
    address: null,
    ...overrides,
  };
}

/** Persona del buscador de personas. */
export function personResult(overrides: Partial<PersonResult> = {}): PersonResult {
  return {
    id: 7,
    firstName: 'Juan Carlos',
    lastName: 'Medina',
    documentType: 'DNI',
    documentNumber: '23456789',
    birthDate: '1975-04-02',
    email: 'jc.medina@correo.com.ar',
    phone: '351 488-9021',
    address: null,
    member: null,
    isTeacher: false,
    isGuardian: false,
    thirdParty: null,
    isCollector: false,
    user: null,
    ...overrides,
  };
}
