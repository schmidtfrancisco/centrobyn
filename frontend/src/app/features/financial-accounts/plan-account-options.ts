import { AccountNode, buildTree } from '../accounts/account-tree';
import { Account } from '../accounts/accounts.service';

/** Por qué una cuenta del plan no se puede usar en una cuenta financiera (igual al `reason` de la API). */
export type InvalidAccountReason = 'INACTIVE' | 'NOT_POSTABLE' | 'NOT_ASSET';

export const INVALID_ACCOUNT_MESSAGES: Record<InvalidAccountReason, string> = {
  INACTIVE: 'La cuenta del plan elegida está inactiva. Elegí otra.',
  NOT_POSTABLE: 'La cuenta del plan elegida no es imputable. Elegí otra.',
  NOT_ASSET: 'La cuenta del plan elegida no es de activo. Elegí otra.',
};

/** `null` si la cuenta del plan se puede usar: activa, imputable y de activo. */
export function invalidReason(account: Account): InvalidAccountReason | null {
  if (!account.isActive) {
    return 'INACTIVE';
  }
  if (!account.isPostable) {
    return 'NOT_POSTABLE';
  }
  if (account.accountType !== 'ASSET') {
    return 'NOT_ASSET';
  }
  return null;
}

/** Una fila del selector de cuenta del plan. */
export interface PlanAccountOption {
  account: Account;
  depth: number;
  /** Solo se eligen las que acepta el filtro; las que agrupan se ven deshabilitadas. */
  selectable: boolean;
}

/**
 * Opciones del selector de cuenta del plan: las cuentas que se pueden elegir
 * y, para ubicarlas, las que las agrupan (deshabilitadas). Con búsqueda, solo
 * las elegibles cuyo número o nombre coincide.
 *
 * @param isSelectable qué cuentas se pueden elegir; por defecto, las activas,
 *                     imputables y de activo (las de una cuenta financiera)
 */
export function planAccountOptions(
  accounts: Account[],
  search = '',
  isSelectable: (account: Account) => boolean = (account) => invalidReason(account) === null,
): PlanAccountOption[] {
  const term = search.trim().toLowerCase();
  const rows: PlanAccountOption[] = [];
  const visit = (nodes: AccountNode[]): boolean => {
    let any = false;
    for (const node of nodes) {
      const selectable = isSelectable(node.account);
      const matches =
        !term ||
        node.account.numberCode.toLowerCase().includes(term) ||
        node.account.name.toLowerCase().includes(term);
      const index = rows.length;
      // Las inactivas no se ofrecen ni como agrupadoras.
      const children = node.account.isActive ? visit(node.children) : false;
      if (selectable && matches) {
        rows.splice(index, 0, { account: node.account, depth: node.depth, selectable: true });
        any = true;
      } else if (children && !term) {
        rows.splice(index, 0, { account: node.account, depth: node.depth, selectable: false });
        any = true;
      } else {
        any = any || children;
      }
    }
    return any;
  };
  visit(buildTree(accounts));
  return term ? rows.map((row) => ({ ...row, depth: 0 })) : rows;
}
