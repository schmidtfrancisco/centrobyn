import { Account } from './accounts.service';

/** Por qué una cuenta no se puede usar como cuenta de ingreso (igual al `reason` de la API). */
export type InvalidIncomeAccountReason = 'INACTIVE' | 'NOT_POSTABLE' | 'NOT_INCOME';

/** Qué le pasó a la cuenta elegida, para completar «ya no se puede usar: …». */
const INVALID_REASONS: Record<InvalidIncomeAccountReason, string> = {
  INACTIVE: 'se desactivó',
  NOT_POSTABLE: 'dejó de aceptar imputaciones',
  NOT_INCOME: 'dejó de ser una cuenta de ingresos',
};

/** `La cuenta 4.1.03 Ingresos por fútbol ya no se puede usar: se desactivó. Elegí otra.` */
export function invalidIncomeMessage(
  account: { numberCode: string; name: string },
  reason: InvalidIncomeAccountReason,
): string {
  return `La cuenta ${account.numberCode} ${account.name} ya no se puede usar: ${INVALID_REASONS[reason]}. Elegí otra.`;
}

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
