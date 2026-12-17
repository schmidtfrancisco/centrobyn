import { monthName } from '../../shared/format/date';
import { ChargePeriod } from '../members/member-charges.service';

/** `{ year: 2026, month: 9 }` → `Sep 2026`. */
export function shortPeriod(period: ChargePeriod): string {
  return `${monthName(period.month).slice(0, 3)} ${period.year}`;
}

/**
 * El concepto de un cargo, sin el período con que termina su descripción: en
 * pantalla va aparte. `Vóley - Sub-14 - Marzo 2026` → `Vóley - Sub-14`.
 */
export function chargeConcept(charge: { description: string; period: ChargePeriod }): string {
  const suffix = ` - ${monthName(charge.period.month)} ${charge.period.year}`;
  return charge.description.endsWith(suffix)
    ? charge.description.slice(0, -suffix.length)
    : charge.description;
}

/** `Cuota societaria - Cadete — Sep 2026`. */
export function chargeLabel(charge: { description: string; period: ChargePeriod }): string {
  return `${chargeConcept(charge)} — ${shortPeriod(charge.period)}`;
}
