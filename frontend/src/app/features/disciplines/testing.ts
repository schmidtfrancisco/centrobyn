import { Discipline } from './disciplines.service';

/** Disciplina de prueba, activa, con precio, cuenta y grupos. */
export function discipline(overrides: Partial<Discipline> = {}): Discipline {
  return {
    id: 1,
    code: 'FUT-INF',
    name: 'Fútbol',
    description: 'Infantiles, juveniles y veteranos',
    icon: 'lucide:football',
    colorHex: '#15803D',
    isActive: true,
    suggestedFeeAmount: 12000,
    incomeAccount: { id: 3, numberCode: '4.1.03', name: 'Ingresos por fútbol' },
    groupsCount: 4,
    ...overrides,
  };
}
