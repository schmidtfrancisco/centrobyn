import { Component, inject, input, output, signal } from '@angular/core';
import { LucideCircleX, LucideRotateCcw, LucideX } from '@lucide/angular';
import { Modal } from '../../shared/modal/modal';
import {
  FinancialAccount,
  FinancialAccountsService,
  describeFinancialAccount,
} from './financial-accounts.service';

/** Modal «Reactivar cuenta»: pide confirmación. Es reversible, así que el botón es el primario. */
@Component({
  selector: 'app-financial-account-reactivate-dialog',
  imports: [Modal, LucideCircleX, LucideRotateCcw, LucideX],
  template: `
    <app-modal
      title="Reactivar cuenta"
      subtitle="Vuelve a estar disponible para registrar cobros, pagos y transferencias."
      size="confirm"
      [icon]="icon"
      (closed)="closed.emit()"
    >
      <div class="flex flex-col gap-0.5 rounded-lg border bg-neutral-50 px-4 py-3">
        <div class="text-sm font-semibold">{{ financialAccount().name }}</div>
        <div class="text-xs text-neutral-500">{{ description() }}</div>
      </div>

      @if (failed()) {
        <div
          role="alert"
          class="flex gap-2 rounded-lg border border-danger-border bg-danger-bg p-3 text-sm text-danger"
        >
          <svg lucideCircleX [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
          <span>No pudimos reactivar la cuenta. Probá de nuevo en unos minutos.</span>
        </div>
      }

      <ng-container modal-footer>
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
          class="inline-flex h-10 items-center gap-2 rounded-md bg-neutral-900 px-4 text-sm font-semibold whitespace-nowrap text-white enabled:cursor-pointer enabled:hover:bg-neutral-700 disabled:cursor-not-allowed disabled:opacity-50"
          [disabled]="saving()"
          (click)="confirm()"
        >
          @if (saving()) {
            <span
              class="inline-block size-3.5 animate-spin rounded-full border-2 border-white/35 border-t-white"
              aria-hidden="true"
            ></span>
          } @else {
            <svg lucideRotateCcw [size]="16" aria-hidden="true"></svg>
          }
          Reactivar cuenta
        </button>
      </ng-container>
    </app-modal>
  `,
})
export class FinancialAccountReactivateDialog {
  private readonly api = inject(FinancialAccountsService);

  readonly financialAccount = input.required<FinancialAccount>();
  readonly reactivated = output<void>();
  readonly closed = output<void>();

  protected readonly icon = LucideRotateCcw;
  protected readonly saving = signal(false);
  protected readonly failed = signal(false);

  protected description(): string {
    return describeFinancialAccount(this.financialAccount());
  }

  protected async confirm(): Promise<void> {
    this.saving.set(true);
    this.failed.set(false);
    try {
      await this.api.reactivate(this.financialAccount().id);
      this.reactivated.emit();
    } catch {
      this.failed.set(true);
    } finally {
      this.saving.set(false);
    }
  }
}
