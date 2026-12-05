import { UserRole } from '../../core/auth/auth.service';
import { formatDocument, formatMemberNumber } from '../../shared/format/person';

/** Nombre de cada rol en la pantalla. */
export const ROLE_LABELS: Record<UserRole, string> = {
  ADMIN: 'Administrador',
  STAFF: 'Secretaría',
  GATEKEEPER: 'Portero',
  TEACHER: 'Profesor',
  MEMBER: 'Socio',
  ACCOUNTANT: 'Contador',
  COLLECTOR: 'Cobrador',
};

/** Roles separados por `·`, en el orden en que llegan: `Secretaría · Cobrador`. */
export function formatRoles(roles: UserRole[]): string {
  return roles.map((role) => ROLE_LABELS[role]).join(' · ');
}

/**
 * Segunda línea de una persona: documento y si es socia.
 * `DNI 38.402.915 · Socio N° 1291` · `Sin documento · No es socio`.
 */
export function userPersonMeta(person: {
  documentType: Parameters<typeof formatDocument>[0];
  documentNumber: string | null;
  member: { memberNumber: number } | null;
}): string {
  const document = person.documentNumber
    ? formatDocument(person.documentType, person.documentNumber)
    : 'Sin documento';
  const member = person.member
    ? `Socio ${formatMemberNumber(person.member.memberNumber)}`
    : 'No es socio';
  return `${document} · ${member}`;
}
