import {
  LucideCircleCheck,
  LucideClock,
  LucideDoorClosed,
  LucideHand,
  LucideHistory,
  LucideHourglass,
  LucideTruck,
  type LucideIcon,
} from '@lucide/angular';
import { VisitResult } from './collection-follow-up.service';

export interface VisitResultStyle {
  label: string;
  /** Clases del badge, escritas completas para que Tailwind las encuentre. */
  badge: string;
  icon: LucideIcon;
}

const GREEN = 'border-success-border bg-success-bg text-success';
const AMBER = 'border-warning-border bg-warning-bg text-warning';
const RED = 'border-danger-border bg-danger-bg text-danger';
const BLUE = 'border-info-border bg-info-bg text-info';
const NEUTRAL = 'border-neutral-200 bg-neutral-100 text-neutral-600';

/** Cómo se ve cada resultado: los tonos e íconos de los resultados del cobrador. */
export const VISIT_RESULTS: Record<VisitResult, VisitResultStyle> = {
  COLLECTED: { label: 'Cobrado', badge: GREEN, icon: LucideCircleCheck },
  NOT_HOME: { label: 'No estaba', badge: AMBER, icon: LucideDoorClosed },
  WILL_PAY_LATER: { label: 'Va a pagar después', badge: AMBER, icon: LucideClock },
  ALREADY_PAID: { label: 'Ya había pagado', badge: BLUE, icon: LucideHistory },
  REFUSED: { label: 'No quiso pagar', badge: RED, icon: LucideHand },
  MOVED: { label: 'Se mudó', badge: NEUTRAL, icon: LucideTruck },
  PENDING: { label: 'Pendiente', badge: AMBER, icon: LucideHourglass },
};

/** El orden de las opciones del filtro: lo logrado, a quién volver y lo que queda. */
export const VISIT_RESULT_ORDER: readonly VisitResult[] = [
  'COLLECTED',
  'ALREADY_PAID',
  'WILL_PAY_LATER',
  'NOT_HOME',
  'REFUSED',
  'MOVED',
  'PENDING',
];

/** Los que hay que volver a visitar o llamar. */
export const CALL_BACK: readonly VisitResult[] = ['WILL_PAY_LATER', 'NOT_HOME'];
