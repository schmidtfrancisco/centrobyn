import { FinancialAccount } from './financial-accounts.service';

/** Cuenta financiera de prueba, activa, sin saldo ni movimientos. */
export function financialAccount(overrides: Partial<FinancialAccount> = {}): FinancialAccount {
  return {
    id: 1,
    name: 'Caja central',
    code: 'CAJA-01',
    accountType: 'CASH',
    account: { id: 3, numberCode: '1.1.01', name: 'Caja' },
    balance: 0,
    hasMovements: false,
    activeCollector: null,
    isActive: true,
    ...overrides,
  };
}
