import { formatPerson } from '../../shared/format/person';
import { Guardian, GuardianRole } from './guardians.service';

/** Cómo se nombra cada otro rol en el aviso de la edición. */
export const GUARDIAN_ROLE_LABELS: Record<GuardianRole, string> = {
  MEMBER: 'socio',
  TEACHER: 'profesor',
  THIRD_PARTY: 'tercero',
  COLLECTOR: 'cobrador',
};

/** Un tramo del aviso: lo que va en negrita, lo que lo precede y lo que lo sigue. */
export interface NoticePart {
  /** Lo que lo separa del anterior: `, ` o ` y `. */
  before: string;
  text: string;
  /** Lo que sigue, sin negrita: la aclaración `(este y Sosa, Lucía)` y, en el último, el punto. */
  after: string;
}

/**
 * Los otros lugares donde figura la persona de un responsable, para el aviso
 * de la edición: sus otros roles y, si lo es de varios socios, a cuántos
 * afecta el cambio. Vacío si solo es responsable de este socio.
 */
export function sharedDataNotice(guardian: Guardian, memberId: number): NoticePart[] {
  const parts: { text: string; note: string }[] = guardian.otherRoles.map((role) => ({
    text: GUARDIAN_ROLE_LABELS[role],
    note: '',
  }));
  const others = guardian.guardianOf.filter((member) => member.memberId !== memberId);
  if (others.length > 0) {
    parts.push({
      text: `responsable de ${others.length + 1} socios`,
      note: ` (este y ${joinWithAnd(others.map(formatPerson))})`,
    });
  }
  return parts.map((part, index) => ({
    before: index === 0 ? '' : index === parts.length - 1 ? ' y ' : ', ',
    text: part.text,
    after: part.note + (index === parts.length - 1 ? '.' : ''),
  }));
}

/** `a`, `a y b`, `a, b y c`. */
export function joinWithAnd(items: string[]): string {
  return items.length <= 1
    ? (items[0] ?? '')
    : `${items.slice(0, -1).join(', ')} y ${items[items.length - 1]}`;
}
