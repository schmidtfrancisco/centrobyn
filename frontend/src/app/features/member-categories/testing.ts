import { MemberCategory } from './member-categories.service';

/** Categoría de prueba, activa, con precio, cuenta y socios. */
export function memberCategory(overrides: Partial<MemberCategory> = {}): MemberCategory {
  return {
    id: 1,
    code: 'CAD',
    name: 'Cadete',
    description: 'Socios de 13 a 17 años.',
    minAge: 13,
    maxAge: 17,
    chargesEnrollment: true,
    incomeAccount: { id: 3, numberCode: '4.1.01', name: 'Cuotas sociales' },
    currentPrice: 8500,
    membersCount: 96,
    isActive: true,
    ...overrides,
  };
}
