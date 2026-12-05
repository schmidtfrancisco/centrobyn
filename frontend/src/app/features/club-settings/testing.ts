import { ClubSettings, OtherConcept } from './club-settings.service';

/** Configuración de prueba: todo configurado, sin grupos ni recibos emitidos. */
export function clubSettings(overrides: Partial<ClubSettings> = {}): ClubSettings {
  return {
    clubName: 'Centro Blanco y Negro',
    gracePeriodDays: 10,
    paymentDueDay: 10,
    morosityProlongedDays: 90,
    fullMemberCategory: { id: 1, name: 'Pleno', isActive: true },
    enrollmentConcept: {
      id: 7,
      name: 'Inscripción',
      isActive: true,
      hasIncomeAccount: true,
      currentPrice: 15000,
    },
    hasGroups: false,
    receiptBooks: {
      desk: { nextNumber: 1521, locked: false },
      collector: { nextNumber: 1, locked: false },
      income: { nextNumber: 1, locked: false },
    },
    ...overrides,
  };
}

export function otherConcept(overrides: Partial<OtherConcept> = {}): OtherConcept {
  return {
    id: 7,
    code: 'INSC',
    name: 'Inscripción',
    isActive: true,
    currentPrice: 15000,
    ...overrides,
  };
}
