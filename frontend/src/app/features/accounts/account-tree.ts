import { Account } from './accounts.service';

/** Una cuenta con su lugar en el árbol. */
export interface AccountNode {
  account: Account;
  depth: number;
  children: AccountNode[];
}

/** Compara números de cuenta por segmento: 1.2 va antes que 1.10. */
export function compareNumberCodes(a: string, b: string): number {
  return a.localeCompare(b, undefined, { numeric: true });
}

/**
 * Arma el árbol a partir de `parentId`. Las hermanas quedan ordenadas por
 * número. Una cuenta cuya madre no vino en la lista se muestra como raíz.
 */
export function buildTree(accounts: Account[]): AccountNode[] {
  const ids = new Set(accounts.map((a) => a.id));
  const byParent = new Map<number | null, Account[]>();
  for (const account of accounts) {
    const parent = account.parentId !== null && ids.has(account.parentId) ? account.parentId : null;
    const siblings = byParent.get(parent) ?? [];
    siblings.push(account);
    byParent.set(parent, siblings);
  }

  const build = (parentId: number | null, depth: number): AccountNode[] =>
    (byParent.get(parentId) ?? [])
      .sort((a, b) => compareNumberCodes(a.numberCode, b.numberCode))
      .map((account) => ({ account, depth, children: build(account.id, depth + 1) }));

  return build(null, 0);
}

/** Recorre el árbol en orden, entrando solo a los nodos que `enter` acepta. */
export function flatten(
  nodes: AccountNode[],
  enter: (node: AccountNode) => boolean = () => true,
): AccountNode[] {
  const rows: AccountNode[] = [];
  const visit = (list: AccountNode[]) => {
    for (const node of list) {
      rows.push(node);
      if (node.children.length > 0 && enter(node)) {
        visit(node.children);
      }
    }
  };
  visit(nodes);
  return rows;
}

/**
 * Número que se sugiere para una cuenta nueva: el siguiente libre entre sus
 * hermanas, respetando el formato del plan (1.1.1.01.001). Sin hermanas, el
 * primero debajo de la madre. Devuelve '' si no puede deducirlo.
 */
export function suggestNumberCode(
  parent: Account | null,
  siblings: Account[],
  used: ReadonlySet<string>,
): string {
  let segments: string[];
  let index: number;

  if (siblings.length > 0) {
    const last = [...siblings]
      .sort((a, b) => compareNumberCodes(a.numberCode, b.numberCode))
      .at(-1)!;
    segments = last.numberCode.split('.');
    index = lastNonZero(segments);
    if (index < 0) {
      index = segments.length - 1;
    }
    if (!bump(segments, index)) {
      return '';
    }
  } else if (parent) {
    segments = parent.numberCode.split('.');
    index = lastNonZero(segments) + 1;
    if (index > 0 && index < segments.length) {
      segments[index] = '1'.padStart(segments[index].length, '0');
    } else {
      segments.push('1');
      index = segments.length - 1;
    }
  } else {
    segments = ['1'];
    index = 0;
  }

  // Si el siguiente ya existe (por ejemplo, una hermana en otra rama), se sigue buscando.
  for (let tries = 0; used.has(segments.join('.')) && tries < 1000; tries++) {
    if (!bump(segments, index)) {
      return '';
    }
  }
  return segments.join('.');
}

function lastNonZero(segments: string[]): number {
  for (let i = segments.length - 1; i >= 0; i--) {
    if (/^\d+$/.test(segments[i]) && Number(segments[i]) !== 0) {
      return i;
    }
  }
  return -1;
}

/** Suma uno al segmento, conservando sus ceros a la izquierda. `false` si no es numérico. */
function bump(segments: string[], index: number): boolean {
  const segment = segments[index];
  if (!/^\d+$/.test(segment)) {
    return false;
  }
  segments[index] = String(Number(segment) + 1).padStart(segment.length, '0');
  return true;
}
