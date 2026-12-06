import { Account } from './accounts.service';

/** Por qué una cuenta no se puede usar como cuenta de ingreso (igual al `reason` de la API). */
export type InvalidIncomeAccountReason = 'INACTIVE' | 'NOT_POSTABLE' | 'NOT_INCOME';

/** `null` si la cuenta se puede usar como cuenta de ingreso: activa, imputable y de ingreso. */
export function invalidIncomeReason(account: Account): InvalidIncomeAccountReason | null {
  if (!account.isActive) {
    return 'INACTIVE';
  }
  if (!account.isPostable) {
    return 'NOT_POSTABLE';
  }
  if (account.accountType !== 'INCOME') {
    return 'NOT_INCOME';
  }
  return null;
}
