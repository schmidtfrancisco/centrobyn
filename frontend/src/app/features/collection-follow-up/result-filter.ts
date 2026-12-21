import { Component, ElementRef, computed, inject, input, output, signal } from '@angular/core';
import { LucideCheck, LucideChevronDown } from '@lucide/angular';
import { VisitResult } from './collection-follow-up.service';
import { VISIT_RESULTS, VISIT_RESULT_ORDER } from './visit-results';

/**
 * Filtro por resultado de la visita: se tildan uno o varios y cada tilde se aplica
 * en el momento. Sin ninguno tildado, se ven todos.
 */
@Component({
  selector: 'app-result-filter',
  imports: [LucideCheck, LucideChevronDown],
  host: {
    class: 'relative block',
    '(document:mousedown)': 'onDocumentMouseDown($event)',
    '(keydown.escape)': 'close()',
  },
  template: `
    <button
      type="button"
      id="result-filter"
      aria-label="Filtrar por resultado"
      [attr.aria-expanded]="open()"
      class="flex h-10 w-full cursor-pointer items-center justify-between gap-2 rounded-md border bg-white px-3 text-left text-sm focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
      [class]="open() ? 'border-neutral-900' : 'border-neutral-300 hover:border-neutral-900'"
      (click)="open.set(!open())"
    >
      <span class="truncate">{{ summary() }}</span>
      <svg
        lucideChevronDown
        [size]="16"
        aria-hidden="true"
        class="flex-none text-neutral-500"
      ></svg>
    </button>

    @if (open()) {
      <div
        role="group"
        aria-label="Resultados"
        class="absolute top-[calc(100%+4px)] left-0 z-50 flex w-60 flex-col rounded-lg border bg-white p-1"
      >
        @for (result of order; track result) {
          @let checked = selected().includes(result);
          <button
            type="button"
            role="checkbox"
            [attr.aria-checked]="checked"
            class="flex h-9 w-full flex-none cursor-pointer items-center gap-2 rounded-md px-3 text-left text-sm hover:bg-neutral-100 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900"
            (click)="toggled.emit(result)"
          >
            <span
              class="flex size-4 flex-none items-center justify-center rounded-xs border"
              [class]="
                checked
                  ? 'border-neutral-900 bg-neutral-900 text-white'
                  : 'border-neutral-300 bg-white'
              "
            >
              @if (checked) {
                <svg lucideCheck [size]="14" aria-hidden="true"></svg>
              }
            </span>
            {{ results[result].label }}
          </button>
        }
      </div>
    }
  `,
})
export class ResultFilter {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  protected readonly results = VISIT_RESULTS;
  protected readonly order = VISIT_RESULT_ORDER;

  readonly selected = input.required<readonly VisitResult[]>();
  readonly toggled = output<VisitResult>();

  protected readonly open = signal(false);
  /** «Resultado», el único elegido, o cuántos. */
  protected readonly summary = computed(() => {
    const selected = this.selected();
    if (selected.length === 0) {
      return 'Resultado: todos';
    }
    return selected.length === 1
      ? VISIT_RESULTS[selected[0]].label
      : `Resultado (${selected.length})`;
  });

  protected close(): void {
    if (this.open()) {
      this.open.set(false);
      this.host.nativeElement.querySelector('button')?.focus();
    }
  }

  /** Un clic fuera del filtro lo cierra. */
  protected onDocumentMouseDown(event: MouseEvent): void {
    if (this.open() && !this.host.nativeElement.contains(event.target as Node)) {
      this.open.set(false);
    }
  }
}
