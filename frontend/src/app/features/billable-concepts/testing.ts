import { BillableConcept } from './billable-concepts.service';

/** Concepto de prueba: el general de Vóley · Sub-14, por defecto y con precio. */
export function activityConcept(overrides: Partial<BillableConcept> = {}): BillableConcept {
  return {
    id: 1,
    chargeType: 'ACTIVITY',
    code: null,
    name: null,
    fullName: 'Vóley · Sub-14',
    isDefault: true,
    isActive: true,
    group: { id: 14, name: 'Sub-14', discipline: { id: 7, name: 'Vóley' } },
    category: null,
    account: { id: 47, numberCode: '4.1.2.07.001', name: 'Vóley' },
    currentPrice: 13000,
    ...overrides,
  };
}

/** Concepto de prueba: el de la categoría Cadete, por defecto y con precio. */
export function membershipConcept(overrides: Partial<BillableConcept> = {}): BillableConcept {
  return {
    id: 20,
    chargeType: 'MEMBERSHIP',
    code: null,
    name: null,
    fullName: 'Cadete',
    isDefault: true,
    isActive: true,
    group: null,
    category: { id: 2, name: 'Cadete' },
    account: { id: 41, numberCode: '4.1.1.01.002', name: 'Cadete' },
    currentPrice: 8500,
    ...overrides,
  };
}

/** Concepto de prueba: un esporádico con cuenta y precio. */
export function otherConcept(overrides: Partial<BillableConcept> = {}): BillableConcept {
  return {
    id: 30,
    chargeType: 'OTHER',
    code: 'ALQ-01',
    name: 'Alquiler de cancha',
    fullName: 'Alquiler de cancha',
    isDefault: false,
    isActive: true,
    group: null,
    category: null,
    account: { id: 42, numberCode: '4.2.1.01.001', name: 'Alquiler de instalaciones' },
    currentPrice: 25000,
    ...overrides,
  };
}
