import { asProblem } from '../../core/api/api-problem';
import { formatDate } from '../../shared/format/date';
import { UnavailableReason } from './charge-issue.service';

/** Por qué un concepto no se emite en un mes, en la celda de la previa. */
export const UNAVAILABLE_LABELS: Record<UnavailableReason, string> = {
  ALREADY_ISSUED: 'Ya emitido',
  NOT_BILLED_MONTH: 'No se cobra',
  OUTSIDE_ENROLLMENT: 'Fuera de la inscripción',
};

export const ZERO_PRICE = 'Precio vigente $0: no se puede emitir';
export const FORBIDDEN = 'Solo la secretaría y la administración pueden emitir cargos.';

type MissingReason = 'NO_PRICE' | 'NO_ACCOUNT' | 'NO_GUARDIAN';

const MISSING_IN_CONCEPT: Record<Exclude<MissingReason, 'NO_GUARDIAN'>, string> = {
  NO_PRICE: 'no tiene precio vigente',
  NO_ACCOUNT: 'no tiene una cuenta de ingresos que se pueda usar',
};

/** Por qué se rechazó, con el detalle de lo que falta si son varias cosas. */
export interface Rejection {
  message: string;
  details: string[];
}

/** @param conceptLabel el nombre con que se ve cada concepto en la pantalla */
export function rejectionOf(error: unknown, conceptLabel: (id: number) => string): Rejection {
  const problem = asProblem(error);
  const details = problem?.details ?? {};
  const concept = () => conceptLabel(Number(details['conceptId']));
  const only = (message: string): Rejection => ({ message, details: [] });
  switch (problem?.code) {
    case 'MISSING_BILLING_DATA': {
      const missing = (details['missing'] ?? []) as {
        reason: MissingReason;
        conceptId: number | null;
      }[];
      return {
        message: 'Faltan datos para facturar. No se emitió ningún cargo.',
        details: missing.map(({ reason, conceptId }) =>
          reason === 'NO_GUARDIAN'
            ? 'El socio es menor de edad y no tiene un responsable primario.'
            : `${conceptLabel(Number(conceptId))} ${MISSING_IN_CONCEPT[reason]}.`,
        ),
      };
    }
    case 'VALIDATION_ERROR':
      return only('Algo de lo elegido ya no corresponde al socio. Revisalo y probá de nuevo.');
    case 'MEMBER_NOT_FOUND':
      return only('El socio ya no existe.');
    case 'MEMBER_INACTIVE':
      return only('El socio está dado de baja: no se le pueden emitir cargos.');
    case 'YEAR_NOT_OPEN':
      return only(yearNotOpen(Number(details['year'])));
    case 'BEFORE_MEMBER_JOINED':
      return only(
        `Es socio desde el ${formatDate(String(details['joinedOn']))}: no se le pueden emitir meses anteriores.`,
      );
    case 'CONCEPT_INACTIVE':
      return only(`${concept()} está desactivado: no se puede emitir.`);
    case 'ZERO_PRICE':
      return only(`El precio vigente de ${concept()} es $0: no se puede emitir.`);
    case 'NOTHING_TO_ISSUE':
      return only('No queda nada para emitir: los cargos elegidos ya estaban emitidos.');
    case 'FORBIDDEN':
      return only(FORBIDDEN);
    default:
      return only('No pudimos emitir los cargos. Probá de nuevo en unos minutos.');
  }
}

export function yearNotOpen(year: number): string {
  return `El año ${year} todavía no está abierto: no tiene períodos de facturación.`;
}
