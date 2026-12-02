import { Account } from '../accounts/accounts.service';
import { invalidReason, planAccountOptions } from './plan-account-options';

function account(
  id: number,
  parentId: number | null,
  numberCode: string,
  name: string,
  extra: Partial<Account> = {},
): Account {
  return {
    id,
    parentId,
    numberCode,
    code: null,
    name,
    accountType: 'ASSET',
    isPostable: true,
    isActive: true,
    ...extra,
  };
}

const PLAN: Account[] = [
  account(1, null, '1', 'Activo', { isPostable: false }),
  account(2, 1, '1.1', 'Activo corriente', { isPostable: false }),
  account(3, 2, '1.1.01', 'Caja'),
  account(4, 2, '1.1.02', 'Bancos'),
  account(5, 2, '1.1.03', 'Vieja', { isActive: false }),
  account(6, 1, '1.2', 'Sin elegibles', { isPostable: false }),
  account(7, 6, '1.2.01', 'Título', { isPostable: false }),
  account(8, null, '4', 'Resultados', { isPostable: false, accountType: null }),
  account(9, 8, '4.1', 'Cuotas', { accountType: 'INCOME' }),
];

describe('planAccountOptions', () => {
  it('ofrece solo activas, imputables y de activo, con sus agrupadoras deshabilitadas', () => {
    const options = planAccountOptions(PLAN);

    expect(options.map((o) => [o.account.numberCode, o.selectable, o.depth])).toEqual([
      ['1', false, 0],
      ['1.1', false, 1],
      ['1.1.01', true, 2],
      ['1.1.02', true, 2],
    ]);
  });

  it('con búsqueda muestra solo las elegibles que coinciden por número o nombre', () => {
    expect(planAccountOptions(PLAN, 'banc').map((o) => o.account.id)).toEqual([4]);
    expect(planAccountOptions(PLAN, '1.1.0').map((o) => o.account.id)).toEqual([3, 4]);
    expect(planAccountOptions(PLAN, 'vieja')).toEqual([]);
    expect(planAccountOptions(PLAN, 'cuotas')).toEqual([]);
  });
});

describe('invalidReason', () => {
  it('dice por qué una cuenta del plan no se puede usar', () => {
    expect(invalidReason(PLAN[2])).toBeNull();
    expect(invalidReason(PLAN[4])).toBe('INACTIVE');
    expect(invalidReason(PLAN[1])).toBe('NOT_POSTABLE');
    expect(invalidReason(PLAN[8])).toBe('NOT_ASSET');
  });
});
