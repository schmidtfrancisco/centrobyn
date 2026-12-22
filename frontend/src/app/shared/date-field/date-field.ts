import {
  Component,
  ElementRef,
  computed,
  inject,
  input,
  model,
  signal,
  viewChild,
} from '@angular/core';
import {
  LucideCalendar,
  LucideChevronDown,
  LucideChevronLeft,
  LucideChevronRight,
} from '@lucide/angular';
import { maskDate, monthName, parseDate, toIso, todayIso } from '../format/date';

const WEEKDAYS = ['L', 'M', 'M', 'J', 'V', 'S', 'D'];
const MIN_YEAR = 1900;

interface Day {
  iso: string;
  day: number;
  disabled: boolean;
}

/**
 * Campo de fecha del design system: texto DD/MM/AAAA (las barras se ponen
 * solas) y un ícono de calendario que abre el selector. Nunca el selector
 * nativo. El valor es el texto escrito; para leerlo, `parseDate`.
 */
@Component({
  selector: 'app-date-field',
  imports: [LucideCalendar, LucideChevronDown, LucideChevronLeft, LucideChevronRight],
  host: {
    class: 'relative block',
    '(document:mousedown)': 'onDocumentMouseDown($event)',
    '(keydown.escape)': 'onEscape($event)',
  },
  template: `
    <input
      #field
      type="text"
      inputmode="numeric"
      autocomplete="off"
      placeholder="DD/MM/AAAA"
      class="h-10 w-full rounded-md border bg-white pr-9 pl-3 text-sm tabular-nums outline-none disabled:cursor-not-allowed disabled:bg-neutral-100 disabled:text-neutral-400"
      [class]="
        invalid()
          ? 'border-danger'
          : 'border-neutral-200 enabled:hover:border-neutral-300 focus:border-neutral-900'
      "
      [id]="inputId()"
      [value]="value()"
      [disabled]="disabled()"
      [attr.aria-invalid]="invalid() ? true : null"
      [attr.aria-describedby]="describedBy()"
      (input)="onInput(field)"
    />
    <button
      type="button"
      class="absolute top-0 right-0 flex h-10 w-9 items-center justify-center rounded-md text-neutral-600 enabled:cursor-pointer enabled:hover:text-neutral-900 disabled:cursor-not-allowed disabled:text-neutral-400 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
      [attr.aria-label]="'Elegir ' + label() + ' en el calendario'"
      [attr.aria-expanded]="open()"
      [disabled]="disabled()"
      (click)="toggle()"
    >
      <svg lucideCalendar [size]="16" aria-hidden="true"></svg>
    </button>

    @if (open()) {
      <div
        #panel
        role="dialog"
        [attr.aria-label]="'Calendario de ' + label()"
        class="absolute top-full z-50 mt-1 flex w-[288px] flex-col gap-3 rounded-lg border bg-white p-3"
        [class]="alignEnd() ? 'right-0 max-w-[calc(100vw-116px)]' : 'left-0'"
      >
        <div class="flex items-center gap-2">
          <button
            type="button"
            aria-label="Mes anterior"
            class="flex size-7 flex-none cursor-pointer items-center justify-center rounded-md hover:bg-neutral-100 disabled:cursor-not-allowed disabled:opacity-50"
            [disabled]="!canGoBack()"
            (click)="shift(-1)"
          >
            <svg lucideChevronLeft [size]="16" aria-hidden="true"></svg>
          </button>
          <div class="relative min-w-0 flex-1">
            <select
              #monthSelect
              aria-label="Mes"
              class="h-8 w-full cursor-pointer appearance-none rounded-md border border-neutral-200 bg-white pr-7 pl-2 text-sm outline-none hover:border-neutral-300 focus:border-neutral-900"
              (change)="month.set(+monthSelect.value)"
            >
              @for (m of months; track m) {
                <option [value]="m" [selected]="m === month()">{{ monthLabel(m) }}</option>
              }
            </select>
            <svg
              lucideChevronDown
              [size]="14"
              aria-hidden="true"
              class="pointer-events-none absolute top-2.5 right-2"
            ></svg>
          </div>
          <div class="relative w-[84px] flex-none">
            <select
              #yearSelect
              aria-label="Año"
              class="h-8 w-full cursor-pointer appearance-none rounded-md border border-neutral-200 bg-white pr-7 pl-2 text-sm tabular-nums outline-none hover:border-neutral-300 focus:border-neutral-900"
              (change)="year.set(+yearSelect.value)"
            >
              @for (y of years(); track y) {
                <option [value]="y" [selected]="y === year()">{{ y }}</option>
              }
            </select>
            <svg
              lucideChevronDown
              [size]="14"
              aria-hidden="true"
              class="pointer-events-none absolute top-2.5 right-2"
            ></svg>
          </div>
          <button
            type="button"
            aria-label="Mes siguiente"
            class="flex size-7 flex-none cursor-pointer items-center justify-center rounded-md hover:bg-neutral-100 disabled:cursor-not-allowed disabled:opacity-50"
            [disabled]="!canGoForward()"
            (click)="shift(1)"
          >
            <svg lucideChevronRight [size]="16" aria-hidden="true"></svg>
          </button>
        </div>

        <div class="grid grid-cols-7 gap-0.5 text-center">
          @for (weekday of weekdays; track $index) {
            <div class="help-text py-1 font-semibold">{{ weekday }}</div>
          }
          @for (blank of leadingBlanks(); track $index) {
            <div></div>
          }
          @for (day of days(); track day.iso) {
            <button
              type="button"
              class="h-8 cursor-pointer rounded-md text-sm tabular-nums disabled:cursor-not-allowed disabled:text-neutral-400"
              [class]="
                day.iso === selected()
                  ? 'bg-neutral-900 font-semibold text-white'
                  : day.iso === today
                    ? 'border border-neutral-300 enabled:hover:bg-neutral-100'
                    : 'enabled:hover:bg-neutral-100'
              "
              [disabled]="day.disabled"
              [attr.aria-label]="day.day + ' de ' + monthLabel(month()) + ' de ' + year()"
              [attr.aria-pressed]="day.iso === selected()"
              (click)="choose(day.iso)"
            >
              {{ day.day }}
            </button>
          }
        </div>
      </div>
    }
  `,
})
export class DateField {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly panel = viewChild<ElementRef<HTMLElement>>('panel');

  /** Texto del campo, DD/MM/AAAA. */
  readonly value = model('');
  readonly inputId = input.required<string>();
  /** Para los textos de accesibilidad: «fecha de alta». */
  readonly label = input('la fecha');
  readonly invalid = input(false);
  readonly disabled = input(false);
  readonly describedBy = input<string | null>(null);
  readonly alignEnd = input(false);
  /** Primera fecha que se puede elegir en el calendario (`AAAA-MM-DD`). */
  readonly min = input<string | null>(null);
  /** Última fecha que se puede elegir en el calendario (`AAAA-MM-DD`). */
  readonly max = input<string | null>(null);

  protected readonly weekdays = WEEKDAYS;
  protected readonly months = Array.from({ length: 12 }, (_, i) => i + 1);
  protected readonly today = todayIso();

  protected readonly open = signal(false);
  protected readonly year = signal(0);
  protected readonly month = signal(1);

  protected readonly selected = computed(() => {
    const parsed = parseDate(this.value(), this.minYear());
    return parsed === 'invalid' ? null : parsed;
  });

  private readonly minYear = computed(() => Number(this.min()?.slice(0, 4) ?? MIN_YEAR));

  private readonly maxYear = computed(() => {
    const max = this.max();
    return max
      ? Number(max.slice(0, 4))
      : Math.max(Number(this.today.slice(0, 4)) + 5, this.minYear());
  });

  protected readonly years = computed(() =>
    Array.from(
      { length: Math.max(this.maxYear() - this.minYear() + 1, 1) },
      (_, i) => this.maxYear() - i,
    ),
  );

  /** Lunes primero: cuántos casilleros vacíos van antes del día 1. */
  protected readonly leadingBlanks = computed(() => {
    const date = new Date(0);
    date.setUTCFullYear(this.year(), this.month() - 1, 1);
    const weekday = date.getUTCDay();
    return Array.from({ length: (weekday + 6) % 7 });
  });

  protected readonly days = computed<Day[]>(() => {
    const date = new Date(0);
    date.setUTCFullYear(this.year(), this.month(), 0);
    const count = date.getUTCDate();
    const [min, max] = [this.min(), this.max()];
    return Array.from({ length: count }, (_, i) => {
      const iso = toIso(this.year(), this.month(), i + 1);
      const disabled = (min !== null && iso < min) || (max !== null && iso > max);
      return { iso, day: i + 1, disabled };
    });
  });

  protected readonly canGoBack = computed(() => this.year() > this.minYear() || this.month() > 1);
  protected readonly canGoForward = computed(
    () => this.year() < this.maxYear() || this.month() < 12,
  );

  protected monthLabel(month: number): string {
    return monthName(month);
  }

  protected onInput(field: HTMLInputElement): void {
    const masked = maskDate(field.value);
    field.value = masked;
    this.value.set(masked);
  }

  /** Abre en el mes de la fecha escrita o, si no hay, en el de hoy; siempre dentro de los límites. */
  protected toggle(): void {
    if (this.open()) {
      this.open.set(false);
      return;
    }
    const [min, max] = [this.min(), this.max()];
    let base = this.selected() ?? this.today;
    if (min !== null && base < min) {
      base = min;
    }
    if (max !== null && base > max) {
      base = max;
    }
    this.year.set(Number(base.slice(0, 4)));
    this.month.set(Number(base.slice(5, 7)));
    this.open.set(true);
    // Dentro de un modal, el calendario puede quedar debajo del borde con scroll.
    setTimeout(() => this.panel()?.nativeElement.scrollIntoView?.({ block: 'nearest' }));
  }

  protected shift(delta: number): void {
    const index = this.year() * 12 + (this.month() - 1) + delta;
    this.year.set(Math.floor(index / 12));
    this.month.set((index % 12) + 1);
  }

  protected choose(iso: string): void {
    const [year, month, day] = iso.split('-');
    this.value.set(`${day}/${month}/${year}`);
    this.close();
  }

  protected close(): void {
    this.open.set(false);
    this.host.nativeElement.querySelector('input')?.focus();
  }

  protected onEscape(event: Event): void {
    if (this.open()) {
      event.stopPropagation();
      this.close();
    }
  }

  protected onDocumentMouseDown(event: MouseEvent): void {
    if (this.open() && !this.host.nativeElement.contains(event.target as Node)) {
      this.open.set(false);
    }
  }
}
