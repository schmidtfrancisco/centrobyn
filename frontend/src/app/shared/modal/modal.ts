import { Component, input, output } from '@angular/core';
import { LucideDynamicIcon, LucideX, type LucideIcon } from '@lucide/angular';

/**
 * Marco de un modal: encabezado con ícono, título (y una bajada opcional) y
 * cerrar; cuerpo con scroll propio y pie con las acciones (`[modal-footer]`).
 * Mide 520 px; las confirmaciones (`size="confirm"`), 480 px, y los que eligen de
 * una lista de cuentas y además el formato (`size="wide"`), 560 px.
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
      class="flex max-h-[min(720px,100%)] flex-col overflow-hidden rounded-lg border bg-white"
      [class]="widths[size()]"
    >
      <div
        class="flex flex-none gap-3 border-b px-6"
        [class.items-start]="subtitle()"
        [class.items-center]="!subtitle()"
        [class.py-6]="roomyHeader()"
        [class.py-4]="!roomyHeader()"
      >
        <span class="flex size-9 flex-none items-center justify-center rounded-full bg-neutral-100">
          <svg [lucideIcon]="icon()" [size]="iconSize()" aria-hidden="true"></svg>
        </span>
        @if (subtitle(); as subtitle) {
          <div class="flex min-w-0 flex-1 flex-col gap-0.5 pt-1">
            <h3 class="text-xl font-semibold">{{ title() }}</h3>
            <p class="flex items-center gap-2 text-sm text-pretty text-neutral-500">
              <ng-content select="[modal-subtitle-icon]" />
              <span>{{ subtitle }}</span>
            </p>
          </div>
        } @else {
          <h3 class="flex-1 text-xl font-semibold">{{ title() }}</h3>
        }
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
  readonly iconSize = input(20);
  readonly roomyHeader = input(false);
  readonly subtitle = input<string | null>(null);
  readonly size = input<'form' | 'confirm' | 'wide'>('form');

  protected readonly widths = { form: 'w-[520px]', confirm: 'w-[480px]', wide: 'w-[560px]' };
  readonly closed = output<void>();
}
