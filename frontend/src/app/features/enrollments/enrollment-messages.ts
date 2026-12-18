import { asProblem } from '../../core/api/api-problem';
import { formatDate } from '../../shared/format/date';
import { AgeRange, formatAgeRange } from '../member-categories/age-range';
import { EnrollmentWarning } from './enrollments.service';

const NO_BILLING = 'no se le va a poder facturar hasta que se cargue el precio';

/** El grupo como se muestra en la inscripción: `Vóley — Sub-14`. */
export function groupLabel(group: { name: string; discipline: { name: string } }): string {
  return `${group.discipline.name} — ${group.name}`;
}

export function ageMessage(age: number, range: AgeRange): string {
  const years = `${age} ${age === 1 ? 'año' : 'años'}`;
  return `La edad del socio (${years}) está fuera del rango del grupo (${formatAgeRange(range)}).`;
}

/** @param concept la tarifa sin precio; `null` si el grupo no tiene ninguna para el socio */
export function priceMessage(concept: { name: string | null } | null): string {
  return concept
    ? `La tarifa ${concept.name ?? 'General'} no tiene precio vigente: ${NO_BILLING}.`
    : `El grupo no tiene ninguna tarifa para este socio: ${NO_BILLING}.`;
}

/** Los avisos con los que se aceptó la inscripción. */
export function warningMessage(warning: EnrollmentWarning): string {
  switch (warning.code) {
    case 'CAPACITY_EXCEEDED': {
      const { capacity, activeEnrollments } = warning.details;
      return `El grupo quedó excedido: ${activeEnrollments} inscriptos para un cupo de ${capacity}.`;
    }
    case 'AGE_OUT_OF_RANGE':
      return ageMessage(warning.details.age, warning.details);
    case 'NO_CURRENT_PRICE':
      return priceMessage(warning.details.concept);
  }
}

export const FEE_UNAVAILABLE = 'La tarifa elegida ya no está disponible. Volvé a seleccionar.';
export const FUTURE_DATE = 'La fecha no puede ser posterior a hoy.';

/** Por qué se rechazó la inscripción y en qué parte del formulario va el mensaje. */
export interface Rejection {
  field: 'date' | 'fee' | 'form';
  message: string;
}

export function rejectionOf(error: unknown): Rejection {
  const problem = asProblem(error);
  const details = problem?.details ?? {};
  const date = (key: string) => formatDate(String(details[key]));
  switch (problem?.code) {
    case 'FUTURE_ENROLLMENT_DATE':
      return { field: 'date', message: FUTURE_DATE };
    case 'BEFORE_MEMBER_JOINED':
      return {
        field: 'date',
        message: `Es socio desde el ${date('joinedOn')}: no se lo puede inscribir con una fecha anterior.`,
      };
    case 'ENROLLMENT_OVERLAP':
      return {
        field: 'date',
        message: `Se superpone con su inscripción del ${date('enrolledOn')} al ${date('endedOn')}. Elegí una fecha posterior a esa baja.`,
      };
    case 'CONCEPT_INACTIVE':
      return {
        field: 'fee',
        message: FEE_UNAVAILABLE,
      };
    case 'VALIDATION_ERROR': {
      const fields = Array.isArray(details['fields']) ? details['fields'] : [];
      if (fields.includes('conceptId')) {
        return {
          field: 'fee',
          message: 'La tarifa elegida no es de este grupo. Volvé a seleccionar.',
        };
      }
      if (fields.includes('enrolledOn')) {
        return { field: 'date', message: 'Revisá este dato.' };
      }
      return { field: 'form', message: 'Hay datos inválidos. Revisalos y probá de nuevo.' };
    }
    case 'ALREADY_ENROLLED': {
      const scheduled = details['endedOn']
        ? `, con la baja programada para el ${date('endedOn')}`
        : '';
      return {
        field: 'form',
        message: `El socio ya está anotado en este grupo desde el ${date('enrolledOn')}${scheduled}.`,
      };
    }
    case 'MEMBER_INACTIVE':
      return {
        field: 'form',
        message: 'El socio está dado de baja. Para inscribirlo, primero hay que reactivarlo.',
      };
    case 'GROUP_INACTIVE':
      return {
        field: 'form',
        message:
          details['reason'] === 'DISCIPLINE'
            ? 'La disciplina del grupo está desactivada: no se puede inscribir a nadie.'
            : 'El grupo está desactivado: no se puede inscribir a nadie.',
      };
    case 'MEMBER_NOT_FOUND':
      return { field: 'form', message: 'El socio ya no existe.' };
    case 'GROUP_NOT_FOUND':
      return { field: 'form', message: 'El grupo ya no existe.' };
    case 'FORBIDDEN':
      return {
        field: 'form',
        message: 'Solo la secretaría y la administración pueden inscribir socios.',
      };
    default:
      return {
        field: 'form',
        message: 'No pudimos guardar la inscripción. Probá de nuevo en unos minutos.',
      };
  }
}

export function beforeEnrollmentMessage(enrolledOn: string): string {
  return `La fecha de baja no puede ser anterior al ${formatDate(enrolledOn)}, cuando se inscribió.`;
}

/**
 * Por qué se rechazó la baja (US-30): por la fecha, porque ya no hay nada que
 * dar de baja (`blocked`) o por otra cosa, y se puede volver a intentar.
 */
export interface EndRejection {
  kind: 'date' | 'blocked' | 'form';
  message: string;
}

export function endRejectionOf(error: unknown): EndRejection {
  const problem = asProblem(error);
  const details = problem?.details ?? {};
  switch (problem?.code) {
    case 'VALIDATION_ERROR':
      return { kind: 'date', message: 'Ingresá una fecha válida (DD/MM/AAAA).' };
    case 'END_BEFORE_ENROLLMENT':
      return { kind: 'date', message: beforeEnrollmentMessage(String(details['enrolledOn'])) };
    case 'ENROLLMENT_ALREADY_ENDED':
      return {
        kind: 'blocked',
        message: `La inscripción ya está cerrada desde el ${formatDate(String(details['endedOn']))}.`,
      };
    case 'ENROLLMENT_NOT_FOUND':
      return { kind: 'blocked', message: 'La inscripción ya no existe.' };
    case 'FORBIDDEN':
      return {
        kind: 'form',
        message: 'Solo la secretaría y la administración pueden dar de baja inscripciones.',
      };
    default:
      return {
        kind: 'form',
        message: 'No pudimos guardar la baja. Probá de nuevo en unos minutos.',
      };
  }
}
