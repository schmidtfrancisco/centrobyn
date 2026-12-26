import { Component, computed, input } from '@angular/core';
import {
  LucideBan,
  LucideCircleCheck,
  LucideDynamicIcon,
  LucideListChecks,
  LucideUserRound,
} from '@lucide/angular';

const BADGES = {
  ACTIVE: {
    label: 'Vigente',
    icon: LucideCircleCheck,
    color: 'border-success-border bg-success-bg text-success',
  },
  CANCELLED: {
    label: 'Anulado',
    icon: LucideBan,
    color: 'border-neutral-200 bg-neutral-100 text-neutral-600',
  },
  PAYER: {
    label: 'Pagador',
    icon: LucideUserRound,
    color: 'border-neutral-200 bg-neutral-100 text-neutral-600',
  },
  CHARGES: {
    label: 'Cargos cubiertos',
    icon: LucideListChecks,
    color: 'border-neutral-200 bg-neutral-100 text-neutral-600',
  },
};

@Component({
  selector: 'app-payment-badge',
  imports: [LucideDynamicIcon],
  host: { class: 'inline-flex' },
  template: `
    <span
      class="inline-flex items-center gap-1 rounded-md border px-2 py-0.5 text-xs font-semibold whitespace-nowrap"
      [class]="muted() ? 'border-neutral-200 bg-neutral-50 text-neutral-600' : badge().color"
    >
      <svg [lucideIcon]="badge().icon" [size]="14" aria-hidden="true"></svg>
      {{ badge().label }}
    </span>
  `,
})
export class PaymentBadge {
  readonly kind = input.required<keyof typeof BADGES>();
  readonly muted = input(false);
  protected readonly badge = computed(() => BADGES[this.kind()]);
}
