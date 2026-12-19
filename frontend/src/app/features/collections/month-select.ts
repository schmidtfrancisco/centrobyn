import { Component, ElementRef, computed, inject, input, output, signal } from '@angular/core';
import { LucideCalendarDays, LucideChevronDown } from '@lucide/angular';
import { currentMonth, monthLabel } from './collections-list';

/** Cinco años para atrás, con el mes en curso primero. */
const MONTHS_OFFERED = 60;

function offeredMonths(): { value: string; label: string }[] {
  const [year, month] = currentMonth().split('-').map(Number);
  return Array.from({ length: MONTHS_OFFERED }, (_, i) => {
    const index = year * 12 + month - 1 - i;
    const value = `${Math.floor(index / 12)}-${String((index % 12) + 1).padStart(2, '0')}`;
    return { value, label: monthLabel(value) };
  });
}

/** Desplegable para elegir un mes, del actual para atrás: no hay cobros con fecha futura. */
@Component({
  selector: 'app-month-select',
  imports: [LucideCalendarDays, LucideChevronDown],
  host: {
    class: 'relative flex w-[200px] flex-col gap-1.5',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'open.set(false)',
  },
  template: `
    <div id="cobros-mes" class="text-xs font-semibold text-neutral-500">Mes</div>
    <button
      type="button"
      id="cobros-mes-valor"
      aria-haspopup="listbox"
      aria-labelledby="cobros-mes cobros-mes-valor"
      [attr.aria-expanded]="open()"
      class="flex h-10 w-full cursor-pointer items-center gap-2 rounded-md border bg-white px-3 text-left text-sm hover:border-neutral-300 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
      (click)="open.set(!open())"
    >
      <svg
        lucideCalendarDays
        [size]="16"
        aria-hidden="true"
        class="flex-none text-neutral-500"
      ></svg>
      <span class="min-w-0 flex-1 truncate">{{ label() }}</span>
      <svg
        lucideChevronDown
        [size]="16"
        aria-hidden="true"
        class="flex-none text-neutral-500"
      ></svg>
    </button>
    @if (open()) {
      <div
        role="listbox"
        aria-labelledby="cobros-mes"
        class="absolute top-[calc(100%+4px)] left-0 z-30 flex max-h-[200px] w-full flex-col overflow-y-auto rounded-lg border bg-white p-1"
      >
        @for (option of options; track option.value) {
          <button
            type="button"
            role="option"
            [attr.aria-selected]="option.value === month()"
            class="w-full flex-none cursor-pointer rounded-md px-3 py-2 text-left text-sm hover:bg-neutral-100 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900"
            [class.font-semibold]="option.value === month()"
            (click)="choose(option.value)"
          >
            {{ option.label }}
          </button>
        }
      </div>
    }
  `,
})
export class MonthSelect {
  /** `AAAA-MM`. */
  readonly month = input.required<string>();
  readonly changed = output<string>();

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  protected readonly options = offeredMonths();
  protected readonly open = signal(false);
  protected readonly label = computed(() => monthLabel(this.month()));

  protected choose(month: string): void {
    this.open.set(false);
    if (month !== this.month()) {
      this.changed.emit(month);
    }
  }

  protected onDocumentClick(event: MouseEvent): void {
    if (!event.composedPath().includes(this.host.nativeElement)) {
      this.open.set(false);
    }
  }
}
