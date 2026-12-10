import { OtherRole } from './teachers.service';

/** Cómo se nombra cada otro rol en el aviso de la edición y en la desactivación. */
export const OTHER_ROLE_LABELS: Record<OtherRole, string> = {
  MEMBER: 'socio',
  GUARDIAN: 'responsable de un socio',
  THIRD_PARTY: 'tercero',
  COLLECTOR: 'cobrador',
};

/** `socio`, `socio y tercero`, `socio, tercero y cobrador`. */
export function joinRoles(roles: OtherRole[]): string {
  const labels = roles.map((role) => OTHER_ROLE_LABELS[role]);
  return labels.length <= 1
    ? (labels[0] ?? '')
    : `${labels.slice(0, -1).join(', ')} y ${labels[labels.length - 1]}`;
}
