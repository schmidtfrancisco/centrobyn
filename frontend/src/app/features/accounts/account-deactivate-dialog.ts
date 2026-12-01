import { Component, inject, input, output, signal } from '@angular/core';
import { LucideCircleX, LucidePower, LucideX } from '@lucide/angular';
import { Modal } from '../../shared/modal/modal';
import { Account, AccountsService } from './accounts.service';

/** Modal «Desactivar cuenta»: pide confirmación antes de desactivarla. */
@Component({
  selector: 'app-account-deactivate-dialog',
  imports: [Modal, LucideCircleX, LucidePower, LucideX],
  template: `
    <app-modal title="Desactivar cuenta" [icon]="icon" (closed)="closed.emit()">
      <div class="flex flex-col gap-0.5 rounded-lg border bg-neutral-50 px-4 py-3">
        <div class="text-sm font-semibold">
          Nº {{ account().numberCode }} · {{ account().name }}
        </div>
      </div>
      <p class="text-sm text-pretty text-neutral-600">
        La cuenta queda inactiva: sigue en el plan, conserva sus movimientos y donde esté asignada.
        Podés reactivarla cuando quieras.
      </p>
      @if (failed()) {
        <div
          role="alert"
          class="flex items-start gap-3 rounded-lg border border-danger-border bg-danger-bg px-4 py-3 text-sm text-danger"
        >
          <svg lucideCircleX [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
          <span>No pudimos desactivar la cuenta. Probá de nuevo en unos minutos.</span>
        </div>
      }

      <ng-container modal-footer>
        <button
          type="button"
          class="flex h-10 cursor-pointer items-center gap-2 rounded-md border bg-white px-4 text-sm font-semibold whitespace-nowrap hover:border-neutral-300 hover:bg-neutral-100"
          (click)="closed.emit()"
        >
          <svg lucideX [size]="16" aria-hidden="true"></svg>
          Cancelar
        </button>
        <button
          type="button"
          class="flex h-10 items-center gap-2 rounded-md border border-danger bg-white px-4 text-sm font-semibold whitespace-nowrap text-danger outline-offset-2 focus-visible:outline-2 focus-visible:outline-danger enabled:cursor-pointer enabled:hover:bg-danger-bg enabled:active:bg-danger-border disabled:cursor-not-allowed disabled:opacity-50"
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
      </ng-container>
    </app-modal>
  `,
})
export class AccountDeactivateDialog {
  private readonly api = inject(AccountsService);

  readonly account = input.required<Account>();
  readonly deactivated = output<void>();
  readonly closed = output<void>();

  protected readonly icon = LucidePower;
  protected readonly saving = signal(false);
  protected readonly failed = signal(false);

  protected async confirm(): Promise<void> {
    this.saving.set(true);
    this.failed.set(false);
    try {
      await this.api.deactivate(this.account().id);
      this.deactivated.emit();
    } catch {
      this.failed.set(true);
    } finally {
      this.saving.set(false);
    }
  }
}
