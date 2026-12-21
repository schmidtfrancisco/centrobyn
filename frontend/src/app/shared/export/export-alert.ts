import { Component, input, output } from '@angular/core';
import { LucideCircleX, LucideRotateCcw, LucideX } from '@lucide/angular';

/** Una exportación que no salió (US-11 y US-110). */
export interface ExportFailure {
  message: string;
  /** Si tiene sentido repetir la misma exportación. */
  retryable: boolean;
}

/** El aviso rojo de una exportación que no salió, con «Volver a intentar» si corresponde. */
@Component({
  selector: 'app-export-alert',
  imports: [LucideCircleX, LucideRotateCcw, LucideX],
  host: {
    role: 'alert',
    class:
      'flex flex-none items-center gap-3 rounded-lg border border-danger-border bg-danger-bg px-4 py-3 text-sm text-danger',
  },
  template: `
    <svg lucideCircleX [size]="16" aria-hidden="true" class="flex-none"></svg>
    <span class="flex-1 text-pretty">{{ failure().message }}</span>
    @if (failure().retryable) {
      <button
        type="button"
        class="inline-flex h-10 cursor-pointer items-center justify-center gap-2 rounded-md border border-danger bg-white px-4 text-sm font-semibold whitespace-nowrap text-danger hover:bg-danger-bg focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900 active:bg-danger-border"
        (click)="retry.emit()"
      >
        <svg lucideRotateCcw [size]="16" aria-hidden="true"></svg>
        Volver a intentar
      </button>
    }
    <button
      type="button"
      aria-label="Cerrar aviso"
      class="flex size-8 flex-none cursor-pointer items-center justify-center rounded-md hover:bg-danger-border focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
      (click)="dismissed.emit()"
    >
      <svg lucideX [size]="16" aria-hidden="true"></svg>
    </button>
  `,
})
export class ExportAlert {
  readonly failure = input.required<ExportFailure>();
  readonly retry = output<void>();
  readonly dismissed = output<void>();
}
