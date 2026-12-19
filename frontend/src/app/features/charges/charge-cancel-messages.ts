import { asProblem } from '../../core/api/api-problem';

export const REASON_REQUIRED = 'El motivo es obligatorio.';

/**
 * Por qué se rechazó la anulación (US-46): por el motivo, porque el cargo ya no
 * se puede anular (`blocked`) o por otra cosa, y se puede volver a intentar.
 */
export interface CancelRejection {
  kind: 'reason' | 'blocked' | 'form';
  message: string;
}

export function cancelRejectionOf(error: unknown): CancelRejection {
  switch (asProblem(error)?.code) {
    case 'VALIDATION_ERROR':
      return { kind: 'reason', message: 'Revisá el motivo.' };
    case 'CHARGE_NOT_PENDING':
      return {
        kind: 'blocked',
        message: 'Este cargo ya no está pendiente: se cobró o se anuló mientras tanto.',
      };
    case 'CHARGE_IN_DEBIT':
      return {
        kind: 'blocked',
        message: 'Este cargo está en el débito automático del mes: no se puede anular.',
      };
    case 'CHARGE_NOT_FOUND':
      return { kind: 'blocked', message: 'Este cargo ya no existe.' };
    case 'FORBIDDEN':
      return {
        kind: 'form',
        message: 'Solo la secretaría y la administración pueden anular cargos.',
      };
    default:
      return {
        kind: 'form',
        message: 'No pudimos anular el cargo. Probá de nuevo en unos minutos.',
      };
  }
}
