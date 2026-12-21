import { Component, computed, input, output } from '@angular/core';
import { LucideReceipt, LucideX } from '@lucide/angular';
import { formatDate } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { formatMemberNumber } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import { UnderConstruction } from '../../shared/under-construction/under-construction';
import { Visit } from './collection-follow-up.service';

/**
 * Modal provisorio del recibo de una visita cobrada, con lo que ya se sabe del pago.
 * El recibo completo (US-53) lo reemplaza por el suyo.
 */
@Component({
  selector: 'app-visit-receipt-dialog',
  imports: [Modal, UnderConstruction, LucideX],
  template: `
    <app-modal [title]="title()" [icon]="receiptIcon" [iconSize]="16" (closed)="closed.emit()">
      <dl class="flex flex-col gap-3 rounded-lg border bg-neutral-50 p-4">
        <div class="flex flex-col gap-1">
          <dt class="data-label">Socio</dt>
          <dd class="text-sm">{{ member() }}</dd>
        </div>
        <div class="flex flex-col gap-1">
          <dt class="data-label">Cobrador</dt>
          <dd class="text-sm">{{ visit().collector.name }}</dd>
        </div>
        <div class="flex flex-col gap-1">
          <dt class="data-label">Importe</dt>
          <dd class="text-sm font-semibold tabular-nums">{{ amount() }}</dd>
        </div>
        @if (visit().visitedOn; as visitedOn) {
          <div class="flex flex-col gap-1">
            <dt class="data-label">Fecha de la visita</dt>
            <dd class="text-sm tabular-nums">{{ formatDate(visitedOn) }}</dd>
          </div>
        }
      </dl>
      <app-under-construction message="Ver el recibo completo todavía no está disponible." />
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
export class VisitReceiptDialog {
  /** Una visita cobrada: siempre tiene su pago. */
  readonly visit = input.required<Visit>();
  readonly closed = output<void>();

  protected readonly receiptIcon = LucideReceipt;
  protected readonly formatDate = formatDate;
  protected readonly title = computed(
    () => `Recibo N° ${this.visit().payment?.receiptNumber ?? ''}`,
  );
  protected readonly member = computed(() => {
    const { name, memberNumber } = this.visit().member;
    return `${name} · ${formatMemberNumber(memberNumber)}`;
  });
  protected readonly amount = computed(() => formatMoney(this.visit().payment?.amount ?? 0));
}
