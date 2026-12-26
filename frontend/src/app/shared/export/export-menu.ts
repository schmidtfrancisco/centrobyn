import { Component, ElementRef, computed, inject, input, output, signal } from '@angular/core';
import {
  LucideChevronDown,
  LucideChevronUp,
  LucideDownload,
  LucideDynamicIcon,
  LucideFileSpreadsheet,
  LucideFileText,
  LucideLoaderCircle,
} from '@lucide/angular';
import { EXPORT_LABELS, ExportFormat } from './export-file';

/**
 * El botón «Exportar» de un reporte (US-110), con el menú de US-11: PDF o Excel. Lo
 * que se proyecta va arriba de las opciones y dice qué se exporta. Mientras se genera
 * un archivo, el botón lo dice y queda deshabilitado.
 */
@Component({
  selector: 'app-export-menu',
  imports: [
    LucideChevronDown,
    LucideChevronUp,
    LucideDownload,
    LucideDynamicIcon,
    LucideLoaderCircle,
  ],
  host: {
    class: 'relative block',
    '(document:mousedown)': 'onDocumentMouseDown($event)',
    '(document:keydown.escape)': 'open.set(false)',
  },
  template: `
    @let item =
      'flex w-full items-center gap-2.5 rounded-md px-3 py-2 text-left text-sm focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900 enabled:cursor-pointer enabled:hover:bg-neutral-100 disabled:cursor-not-allowed disabled:opacity-50';
    <button
      type="button"
      aria-haspopup="menu"
      [attr.aria-expanded]="open()"
      [attr.aria-busy]="exporting() !== null"
      class="inline-flex h-10 items-center justify-center gap-2 rounded-md border border-neutral-300 bg-white px-4 text-sm font-semibold whitespace-nowrap focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900 enabled:cursor-pointer enabled:hover:border-neutral-900 enabled:hover:bg-neutral-100 disabled:cursor-not-allowed"
      [class.opacity-50]="disabled() && !exporting()"
      [disabled]="exporting() !== null || disabled()"
      (click)="open.set(!open())"
    >
      @if (exporting(); as format) {
        <svg lucideLoaderCircle [size]="16" aria-hidden="true" class="animate-spin"></svg>
        Generando {{ labels[format] }}…
      } @else {
        <svg lucideDownload [size]="16" aria-hidden="true"></svg>
        Exportar
        @if (open()) {
          <svg lucideChevronUp [size]="16" aria-hidden="true" class="text-neutral-500"></svg>
        } @else {
          <svg lucideChevronDown [size]="16" aria-hidden="true" class="text-neutral-500"></svg>
        }
      }
    </button>
    @if (open()) {
      <div
        role="menu"
        aria-label="Exportar"
        class="absolute top-[calc(100%+4px)] right-0 z-20 flex w-[260px] flex-col rounded-lg border bg-white p-1 shadow-[0_4px_12px_rgba(23,23,23,0.08)]"
      >
        <div class="px-3 py-2 text-xs leading-4 text-neutral-500"><ng-content /></div>
        @for (format of formats(); track format) {
          <button
            type="button"
            role="menuitem"
            [class]="item"
            [disabled]="!available()"
            (click)="choose(format)"
          >
            <svg
              [lucideIcon]="options[format].icon"
              [size]="16"
              aria-hidden="true"
              class="flex-none"
            ></svg>
            <span class="flex flex-col gap-0.5">
              <span class="font-semibold">{{ labels[format] }}</span>
              <span class="text-xs text-neutral-500">{{ options[format].description }}</span>
            </span>
          </button>
        }
      </div>
    }
  `,
})
export class ExportMenu {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  protected readonly labels = EXPORT_LABELS;
  protected readonly options = {
    pdf: { icon: LucideFileText, description: 'Para imprimir o compartir' },
    xlsx: { icon: LucideFileSpreadsheet, description: 'Para trabajar los datos (.xlsx)' },
  };
  protected readonly formats = computed<readonly ExportFormat[]>(() =>
    this.excelFirst() ? ['xlsx', 'pdf'] : ['pdf', 'xlsx'],
  );

  /** El formato que se está generando; mientras tanto no se puede pedir otro. */
  readonly exporting = input<ExportFormat | null>(null);
  /** El botón no se puede usar, por ejemplo mientras carga el reporte. */
  readonly disabled = input(false);
  /** Hay algo para exportar; si no, el menú se abre pero las opciones no se pueden elegir. */
  readonly available = input(true);
  readonly excelFirst = input(false);

  readonly chosen = output<ExportFormat>();

  protected readonly open = signal(false);

  protected choose(format: ExportFormat): void {
    this.open.set(false);
    this.chosen.emit(format);
  }

  /** Un clic fuera del menú lo cierra. */
  protected onDocumentMouseDown(event: MouseEvent): void {
    if (this.open() && !this.host.nativeElement.contains(event.target as Node)) {
      this.open.set(false);
    }
  }
}
