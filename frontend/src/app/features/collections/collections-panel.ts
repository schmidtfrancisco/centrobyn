import { Component, input, output } from '@angular/core';
import {
  LucideCircleX,
  LucideDownload,
  LucideLoaderCircle,
  LucideRotateCcw,
  LucideShieldX,
} from '@lucide/angular';
import { CollectionsList } from './collections-list';
import { MonthSelect } from './month-select';

/**
 * Lo común a los cobros de un profesor y a los de un grupo: el mes, «Exportar»
 * y los estados de la carga. Otro filtro va con el atributo `filters`; el
 * listado, como contenido, se ve cuando terminó de cargar.
 */
@Component({
  selector: 'app-collections-panel',
  imports: [
    MonthSelect,
    LucideCircleX,
    LucideDownload,
    LucideLoaderCircle,
    LucideRotateCcw,
    LucideShieldX,
  ],
  host: { class: 'flex flex-none flex-col gap-6' },
  template: `
    @let button =
      'inline-flex h-10 flex-none items-center justify-center gap-2 rounded-md border border-neutral-300 bg-white px-4 text-sm font-semibold whitespace-nowrap focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900 enabled:cursor-pointer enabled:hover:border-neutral-900 enabled:hover:bg-neutral-100 disabled:cursor-not-allowed';
    @let state = list();
    @let unavailable = state.status() !== 'ready' || !canExport();
    @if (state.status() !== 'forbidden') {
      <div class="flex items-end justify-between gap-4">
        <div class="flex items-end gap-3">
          <app-month-select [month]="month()" (changed)="monthChanged.emit($event)" />
          <ng-content select="[filters]" />
        </div>
        <button
          type="button"
          [class]="button"
          [class.opacity-50]="unavailable && !state.exporting()"
          [disabled]="unavailable || state.exporting()"
          [attr.aria-busy]="state.exporting()"
          (click)="state.export()"
        >
          @if (state.exporting()) {
            <svg lucideLoaderCircle [size]="16" aria-hidden="true" class="animate-spin"></svg>
            Generando Excel…
          } @else {
            <svg lucideDownload [size]="16" aria-hidden="true"></svg>
            Exportar
          }
        </button>
      </div>
    }
    @if (state.exportFailed()) {
      <div
        role="alert"
        class="flex items-center gap-3 rounded-lg border border-danger-border bg-danger-bg px-4 py-3 text-sm text-danger"
      >
        <svg lucideCircleX [size]="16" aria-hidden="true" class="flex-none"></svg>
        No se pudo generar el Excel. No se descargó nada; podés volver a intentar.
      </div>
    }
    @switch (state.status()) {
      @case ('loading') {
        <div
          role="status"
          class="flex items-center justify-center gap-2 py-16 text-sm text-neutral-500"
        >
          <svg lucideLoaderCircle [size]="16" aria-hidden="true" class="animate-spin"></svg>
          Cargando los cobros…
        </div>
      }
      @case ('error') {
        <div role="alert" class="flex flex-col items-center gap-3 py-16 text-center">
          <p class="text-sm text-neutral-500">No pudimos cargar los cobros.</p>
          <button type="button" [class]="button" (click)="state.load()">
            <svg lucideRotateCcw [size]="16" aria-hidden="true"></svg>
            Reintentar
          </button>
        </div>
      }
      @case ('forbidden') {
        <div role="alert" class="flex flex-col items-center gap-2 py-16 text-center">
          <svg lucideShieldX [size]="16" aria-hidden="true" class="text-neutral-600"></svg>
          <div class="text-base font-semibold">No tenés acceso a los cobros</div>
          <p class="text-sm text-neutral-500">Los ven la secretaría y la administración.</p>
        </div>
      }
      @case ('ready') {
        <ng-content />
      }
    }
  `,
})
export class CollectionsPanel {
  readonly list = input.required<CollectionsList<unknown>>();
  /** `AAAA-MM`. */
  readonly month = input.required<string>();
  /** Si hay algún grupo elegido. */
  readonly canExport = input(true);
  readonly monthChanged = output<string>();
}
