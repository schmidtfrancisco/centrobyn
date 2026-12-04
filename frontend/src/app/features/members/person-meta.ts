import { formatDate } from '../../shared/format/date';
import { formatDocument, formatMemberNumber } from '../../shared/format/person';
import { PersonResult } from './members.service';

/**
 * Segunda línea de una persona en el buscador: documento y fecha de
 * nacimiento o, si ya es socia, su número. Lo que falta se dice.
 */
export function personMeta(person: PersonResult): string {
  const document = person.documentNumber
    ? formatDocument(person.documentType, person.documentNumber)
    : 'Sin documento';
  if (person.member) {
    return `${document} · ${formatMemberNumber(person.member.memberNumber)}`;
  }
  const birth = person.birthDate ? formatDate(person.birthDate) : 'Sin fecha de nacimiento';
  return `${document} · ${birth}`;
}
