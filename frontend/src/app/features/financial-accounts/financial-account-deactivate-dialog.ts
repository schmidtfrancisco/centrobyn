import { Component, OnInit, inject, input, output, signal } from '@angular/core';
import { LucideCircleX, LucidePower, LucideX } from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { formatMoney } from '../../shared/format/money';
import { formatPerson } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import {
  FinancialAccount,
  FinancialAccountsService,
  describeFinancialAccount,
} from './financial-accounts.service';

/** Por qué no se puede desactivar: tiene saldo o es de un cobrador activo. */
type Blocked =
  | { reason: 'balance'; balance: number }
  | { reason: 'collector'; collector: { firstName: string; lastName: string } };

/**
 * Modal «Desactivar cuenta». Si la cuenta tiene saldo o es de un cobrador
 * activo, explica el motivo y solo deja cerrar; si no, pide confirmación.
 * El servidor valida igual: si algo cambió desde que se cargó el listado,
 * su rechazo pasa a la vista de bloqueada.
 */
@Component({
  selector: 'app-financial-account-deactivate-dialog',
  imports: [Modal, LucideCircleX, LucidePower, LucideX],
  template: `
    <app-modal
      title="Desactivar cuenta"
      subtitle="Deja de estar disponible para registrar cobros, pagos y transferencias."
      size="confirm"
      [icon]="icon"
      (closed)="closed.emit()"
    >
      <div class="flex flex-col gap-0.5 rounded-lg border bg-neutral-50 px-4 py-3">
        <div class="text-sm font-semibold">{{ financialAccount().name }}</div>
        <div class="text-xs text-neutral-500">{{ description() }}</div>
      </div>

      @if (blocked(); as blocked) {
        <div
          role="alert"
          class="flex gap-2 rounded-lg border border-danger-border bg-danger-bg p-3 text-sm text-danger"
        >
          <svg lucideCircleX [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
          <div class="flex min-w-0 flex-col gap-0.5">
            <div class="font-semibold">No se puede desactivar</div>
            <div class="text-pretty">
              @if (blocked.reason === 'balance') {
                Tiene un saldo de {{ formatMoney(blocked.balance) }}. Transferí o retirá el saldo y
                volvé a intentar.
              } @else {
                Es la cuenta a rendir del cobrador {{ formatPerson(blocked.collector) }}, que está
                activo. Desactivá primero al cobrador.
              }
            </div>
          </div>
        </div>
      } @else if (failed()) {
        <div
          role="alert"
          class="flex gap-2 rounded-lg border border-danger-border bg-danger-bg p-3 text-sm text-danger"
        >
          <svg lucideCircleX [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
          <span>No pudimos desactivar la cuenta. Probá de nuevo en unos minutos.</span>
        </div>
      }

      <ng-container modal-footer>
        @if (blocked()) {
          <button
            type="button"
            class="inline-flex h-10 cursor-pointer items-center gap-2 rounded-md border bg-white px-4 text-sm font-semibold whitespace-nowrap hover:bg-neutral-100"
            (click)="closed.emit()"
          >
            <svg lucideX [size]="16" aria-hidden="true"></svg>
            Cerrar
          </button>
        } @else {
          <button
            type="button"
            class="inline-flex h-10 cursor-pointer items-center gap-2 rounded-md border bg-white px-4 text-sm font-semibold whitespace-nowrap hover:bg-neutral-100"
            (click)="closed.emit()"
          >
            <svg lucideX [size]="16" aria-hidden="true"></svg>
            Cancelar
          </button>
          <button
            type="button"
            class="inline-flex h-10 items-center gap-2 rounded-md border border-danger bg-white px-4 text-sm font-semibold whitespace-nowrap text-danger enabled:cursor-pointer enabled:hover:bg-danger-bg enabled:active:bg-danger-border disabled:cursor-not-allowed disabled:opacity-50"
            [disabled]="saving()"
            (click)="confirm()"
          >
            @if (saving()) {
              <span
                class="inline-block size-3.5 animate-spin rounded-full border-2 border-danger/35 border-t-danger"
                aria-hidden="true"
              ></span>
            } @else {
              <svg lucidePower [size]="16" aria-hidden="true"></svg>
            }
            Desactivar cuenta
          </button>
        }
      </ng-container>
    </app-modal>
  `,
})
export class FinancialAccountDeactivateDialog implements OnInit {
  private readonly api = inject(FinancialAccountsService);

  readonly financialAccount = input.required<FinancialAccount>();
  readonly deactivated = output<void>();
  readonly closed = output<void>();

  protected readonly icon = LucidePower;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPerson = formatPerson;

  protected readonly blocked = signal<Blocked | null>(null);
  protected readonly saving = signal(false);
  protected readonly failed = signal(false);

  protected description(): string {
    return describeFinancialAccount(this.financialAccount());
  }

  ngOnInit(): void {
    const account = this.financialAccount();
    if (account.balance !== 0) {
      this.blocked.set({ reason: 'balance', balance: account.balance });
    } else if (account.activeCollector) {
      this.blocked.set({ reason: 'collector', collector: account.activeCollector });
    }
  }

  protected async confirm(): Promise<void> {
    this.saving.set(true);
    this.failed.set(false);
    try {
      await this.api.deactivate(this.financialAccount().id);
      this.deactivated.emit();
    } catch (error) {
      const problem = asProblem(error);
      const details = problem?.details ?? {};
      if (problem?.code === 'NONZERO_BALANCE') {
        this.blocked.set({ reason: 'balance', balance: Number(details['balance']) });
      } else if (problem?.code === 'ACTIVE_COLLECTOR_ACCOUNT' && details['collector']) {
        this.blocked.set({
          reason: 'collector',
          collector: details['collector'] as { firstName: string; lastName: string },
        });
      } else {
        this.failed.set(true);
      }
    } finally {
      this.saving.set(false);
    }
  }
}
