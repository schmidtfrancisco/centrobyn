import { Component, computed, input, output } from '@angular/core';
import { LucideBan, LucideReceipt, LucideX } from '@lucide/angular';
import { formatMoney } from '../../shared/format/money';
import { formatMemberNumber, formatPerson } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import { UnderConstruction } from '../../shared/under-construction/under-construction';
import { MemberProfile } from './members.service';

/** Lo que se puede hacer con un cargo desde la ficha del socio. */
export type ChargeAction = 'cancel' | 'receipt';

/** Lo que el modal muestra del cargo. */
export interface ChargeSummary {
  id: number;
  period: string;
  description: string;
  amount: number;
  /** Solo para ver el recibo: el pago que cubrió el cargo. */
  paymentId?: number | null;
}

const DIALOGS = {
  cancel: { title: 'Anular cargo', icon: LucideBan },
  receipt: { title: 'Recibo del pago', icon: LucideReceipt },
};

/**
 * Modal provisorio de una acción sobre un cargo, con el socio y el cargo ya
 * cargados. La anulación (US-46) y el recibo (US-53) lo reemplazan por el suyo.
 */
@Component({
  selector: 'app-charge-action-dialog',
  imports: [Modal, UnderConstruction, LucideX],
  template: `
    <app-modal
      [title]="dialog().title"
      [icon]="dialog().icon"
      [iconSize]="16"
      (closed)="closed.emit()"
    >
      <dl class="flex flex-col gap-3 rounded-lg border bg-neutral-50 p-4">
        <div class="flex flex-col gap-1">
          <dt class="data-label">Socio</dt>
          <dd class="text-sm">{{ memberLabel() }}</dd>
        </div>
        <div class="flex flex-col gap-1">
          <dt class="data-label">Cargo</dt>
          <dd class="text-sm">{{ chargeLabel() }}</dd>
        </div>
      </dl>
      <app-under-construction message="Esta acción todavía no está disponible." />
      <button
        modal-footer
        type="button"
        class="inline-flex h-10 cursor-pointer items-center justify-center gap-2 rounded-md border border-neutral-200 bg-white px-4 text-sm font-semibold text-neutral-900 hover:border-neutral-300 hover:bg-neutral-100"
        (click)="closed.emit()"
      >
        <svg lucideX [size]="16" aria-hidden="true"></svg>
        Cerrar
      </button>
    </app-modal>
  `,
})
export class ChargeActionDialog {
  readonly action = input.required<ChargeAction>();
  readonly member = input.required<MemberProfile>();
  readonly charge = input.required<ChargeSummary>();
  readonly closed = output<void>();

  protected readonly dialog = computed(() => DIALOGS[this.action()]);
  protected readonly memberLabel = computed(() => {
    const member = this.member();
    return `${formatPerson(member.person)} · ${formatMemberNumber(member.memberNumber)}`;
  });
  protected readonly chargeLabel = computed(() => {
    const { period, description, amount } = this.charge();
    return `${period} · ${description} · ${formatMoney(amount)}`;
  });
}
