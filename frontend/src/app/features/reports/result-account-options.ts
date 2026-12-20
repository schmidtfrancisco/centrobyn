import { AccountNode, buildTree } from '../accounts/account-tree';
import { Account, AccountType } from '../accounts/accounts.service';

/** Una fila del selector de cuentas: las que agrupan se ven, pero no se tildan. */
export interface ResultAccountOption {
  account: Account;
  depth: number;
  selectable: boolean;
}

/** Los tipos de cuenta de resultado: las que reciben ingresos o gastos. */
export const RESULT_ACCOUNT_TYPES: readonly AccountType[] = ['INCOME', 'EXPENSE'];

/** Las imputables de esos tipos, activas o no: una desactivada pudo tener movimientos. */
function isSelectable(account: Account, types: readonly AccountType[]): boolean {
  return account.isPostable && account.accountType !== null && types.includes(account.accountType);
}

function normalize(text: string): string {
  return text
    .normalize('NFD')
    .replace(/\p{Diacritic}/gu, '')
    .toLowerCase();
}

/**
 * El árbol del plan con las cuentas de esos tipos (de ingreso y de gasto, si no se
 * dice) y las que las agrupan. Con búsqueda, solo las que se pueden elegir y
 * coinciden por número o nombre.
 */
export function resultAccountOptions(
  accounts: Account[],
  search = '',
  types: readonly AccountType[] = RESULT_ACCOUNT_TYPES,
): ResultAccountOption[] {
  const visit = (nodes: AccountNode[]): ResultAccountOption[] =>
    nodes.flatMap(({ account, depth, children }) => {
      const below = visit(children);
      const selectable = isSelectable(account, types);
      return selectable || below.length ? [{ account, depth, selectable }, ...below] : [];
    });
  const options = visit(buildTree(accounts));
  const term = normalize(search.trim());
  return term
    ? options
        .filter(
          ({ account, selectable }) =>
            selectable && normalize(`${account.numberCode} ${account.name}`).includes(term),
        )
        .map((option) => ({ ...option, depth: 0 }))
    : options;
}
