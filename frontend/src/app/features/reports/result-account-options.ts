import { AccountNode, buildTree } from '../accounts/account-tree';
import { Account } from '../accounts/accounts.service';

/** Una fila del selector de cuentas: las que agrupan se ven, pero no se tildan. */
export interface ResultAccountOption {
  account: Account;
  depth: number;
  selectable: boolean;
}

/** Las que reciben ingresos o gastos, activas o no: una desactivada pudo tener movimientos. */
function isResultAccount(account: Account): boolean {
  return (
    account.isPostable && (account.accountType === 'INCOME' || account.accountType === 'EXPENSE')
  );
}

function normalize(text: string): string {
  return text
    .normalize('NFD')
    .replace(/\p{Diacritic}/gu, '')
    .toLowerCase();
}

/**
 * El árbol del plan con las cuentas de ingreso y de gasto y las que las agrupan.
 * Con búsqueda, solo las que se pueden elegir y coinciden por número o nombre.
 */
export function resultAccountOptions(accounts: Account[], search = ''): ResultAccountOption[] {
  const visit = (nodes: AccountNode[]): ResultAccountOption[] =>
    nodes.flatMap(({ account, depth, children }) => {
      const below = visit(children);
      const selectable = isResultAccount(account);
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
