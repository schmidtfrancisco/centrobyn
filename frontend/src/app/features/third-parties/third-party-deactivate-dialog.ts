import { Component, inject, input, output, signal } from '@angular/core';
import { LucideCircleX, LucidePower, LucideX } from '@lucide/angular';
import { formatTaxId } from '../../shared/format/tax-id';
import { Modal } from '../../shared/modal/modal';
import { ThirdPartiesService, ThirdPartyListItem } from './third-parties.service';

/**
 * Modal «Desactivar tercero»: pide confirmación. Los gastos e ingresos ya
 * registrados siguen vigentes y a su nombre; se puede reactivar.
 */
@Component({
  selector: 'app-third-party-deactivate-dialog',
  imports: [Modal, LucideCircleX, LucidePower, LucideX],
  template: `
    <app-modal
      title="Desactivar tercero"
      subtitle="Deja de ofrecerse al registrar gastos e ingresos. Lo ya registrado sigue a su nombre."
      size="confirm"
      [icon]="icon"
      (closed)="closed.emit()"
    >
      <div class="flex flex-col gap-0.5 rounded-lg border bg-neutral-50 px-4 py-3">
        <div class="text-sm font-semibold">{{ thirdParty().legalName }}</div>
        <div class="text-xs text-neutral-500">
          {{ thirdParty().taxId ? 'CUIT ' + formatTaxId(thirdParty().taxId!) : 'Sin CUIT' }}
        </div>
      </div>

      @if (failed()) {
        <div
          role="alert"
          class="flex gap-2 rounded-lg border border-danger-border bg-danger-bg p-3 text-sm text-danger"
        >
          <svg lucideCircleX [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
          <span>No pudimos desactivar el tercero. Probá de nuevo en unos minutos.</span>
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
          Desactivar tercero
        </button>
      </ng-container>
    </app-modal>
  `,
})
export class ThirdPartyDeactivateDialog {
  private readonly api = inject(ThirdPartiesService);

  readonly thirdParty = input.required<ThirdPartyListItem>();
  readonly deactivated = output<void>();
  readonly closed = output<void>();

  protected readonly icon = LucidePower;
  protected readonly formatTaxId = formatTaxId;
  protected readonly saving = signal(false);
  protected readonly failed = signal(false);

  protected async confirm(): Promise<void> {
    this.saving.set(true);
    this.failed.set(false);
    try {
      await this.api.deactivate(this.thirdParty().id);
      this.deactivated.emit();
    } catch {
      this.failed.set(true);
    } finally {
      this.saving.set(false);
    }
  }
}
