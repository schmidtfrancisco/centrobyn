import { Component, input, output } from '@angular/core';
import { LucideDynamicIcon, LucideX, type LucideIcon } from '@lucide/angular';

/**
 * Marco de un modal de 520 px: encabezado con ícono, título y cerrar; cuerpo
 * con scroll propio y pie con las acciones (`[modal-footer]`).
 * Se cierra con la X o con Escape; no al hacer clic afuera, para no perder lo cargado.
 */
@Component({
  selector: 'app-modal',
  imports: [LucideDynamicIcon, LucideX],
  host: {
    class: 'fixed inset-0 z-20 flex items-center justify-center bg-neutral-900/40 p-8',
    '(document:keydown.escape)': 'closed.emit()',
  },
  template: `
    <div
      role="dialog"
      aria-modal="true"
      [attr.aria-label]="title()"
      class="flex max-h-[min(720px,100%)] w-[520px] flex-col overflow-hidden rounded-lg border bg-white"
    >
      <div class="flex flex-none items-center gap-3 border-b px-6 py-4">
        <span class="flex size-9 flex-none items-center justify-center rounded-full bg-neutral-100">
          <svg [lucideIcon]="icon()" [size]="20" aria-hidden="true"></svg>
        </span>
        <h3 class="flex-1 text-xl font-semibold">{{ title() }}</h3>
        <button
          type="button"
          aria-label="Cerrar"
          class="flex size-9 flex-none cursor-pointer items-center justify-center rounded-md hover:bg-neutral-100"
          (click)="closed.emit()"
        >
          <svg lucideX [size]="20" aria-hidden="true"></svg>
        </button>
      </div>
      <div class="flex min-h-0 flex-1 flex-col gap-5 overflow-y-auto p-6">
        <ng-content />
      </div>
      <div class="flex flex-none items-center justify-end gap-3 border-t px-6 py-4">
        <ng-content select="[modal-footer]" />
      </div>
    </div>
  `,
})
export class Modal {
  readonly title = input.required<string>();
  readonly icon = input.required<LucideIcon>();
  readonly closed = output<void>();
}
