import { Component, input, model } from '@angular/core';
import { LucideCircleX, LucideFileCheck, LucideRotateCcw, LucideX } from '@lucide/angular';
import { formatDate } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { CheckForm } from './check-form';
import { CheckRequest } from './payments.service';

/**
 * El cheque con que se paga (US-59): sus datos o, una vez agregado, el cheque.
 * Un cobro lleva uno solo: para usar otro hay que reemplazarlo.
 */
@Component({
  selector: 'app-payment-check',
  imports: [CheckForm, LucideCircleX, LucideFileCheck, LucideRotateCcw, LucideX],
  template: `
    @let linkButton =
      'inline-flex cursor-pointer items-center gap-1 text-sm font-semibold whitespace-nowrap hover:underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900';

    <section aria-labelledby="payment-check" class="rounded-lg border bg-white">
      <h2
        id="payment-check"
        class="flex items-center gap-2 border-b px-6 py-3.5 text-sm font-semibold"
      >
        <svg lucideFileCheck [size]="16" aria-hidden="true"></svg>
        Cheque
      </h2>
      <div class="flex flex-col gap-4 p-6">
        @let loaded = check();
        @if (loaded && !replacing()) {
          <div
            data-testid="loaded-check"
            class="flex items-center gap-3 rounded-md border bg-neutral-50 px-4 py-3"
          >
            <span
              class="flex size-9 flex-none items-center justify-center rounded-full bg-neutral-100"
            >
              <svg lucideFileCheck [size]="16" aria-hidden="true"></svg>
            </span>
            <div class="flex min-w-0 flex-1 flex-col gap-0.5 tabular-nums">
              <div class="flex flex-wrap items-center gap-x-2 gap-y-1">
                <span class="text-sm font-semibold wrap-anywhere">
                  N° {{ loaded.number }} · {{ loaded.bank }}
                </span>
                @if (rejection(); as rejection) {
                  <span
                    class="inline-flex items-center gap-1 rounded-md border border-danger-border bg-danger-bg px-2 py-0.5 text-xs font-semibold whitespace-nowrap text-danger"
                  >
                    <svg lucideCircleX [size]="14" aria-hidden="true"></svg>
                    {{ rejection }}
                  </span>
                }
              </div>
              <div class="text-xs text-neutral-500">
                {{ formatMoney(loaded.amount) }} · Pago {{ formatDate(loaded.dueDate) }}
              </div>
            </div>
            <div class="flex flex-none flex-col items-end gap-1.5">
              <button
                type="button"
                aria-label="Reemplazar el cheque"
                [class]="linkButton"
                (click)="replacing.set(true)"
              >
                <svg lucideRotateCcw [size]="14" aria-hidden="true"></svg>
                Reemplazar
              </button>
              <button
                type="button"
                aria-label="Quitar el cheque"
                [class]="linkButton"
                (click)="check.set(null)"
              >
                <svg lucideX [size]="14" aria-hidden="true"></svg>
                Quitar
              </button>
            </div>
          </div>
          <div class="help-text text-pretty">Un cobro con dos cheques son dos cobros.</div>
        } @else {
          <app-check-form
            [initial]="loaded"
            (added)="load($event)"
            (cancelled)="replacing.set(false)"
          />
        }
      </div>
    </section>
  `,
})
export class PaymentCheck {
  readonly check = model<CheckRequest | null>(null);
  /** Mientras se reemplaza, el anterior sigue cargado por si se cancela. */
  readonly replacing = model(false);
  /** Por qué lo rechazó el servidor, en dos palabras. */
  readonly rejection = input<string | null>(null);

  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;

  protected load(check: CheckRequest): void {
    this.replacing.set(false);
    this.check.set(check);
  }
}
