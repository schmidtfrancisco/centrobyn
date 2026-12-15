import {
  Component,
  ElementRef,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { LucideChevronDown } from '@lucide/angular';
import { formatMoney } from '../../shared/format/money';
import { BillableConcept } from '../billable-concepts/billable-concepts.service';

/** Sin elegir ninguna: se le cobra la que le corresponda por su categoría. */
const AUTOMATIC = 'Sin seleccionar — se aplica automáticamente';

/** `General`, `Medio mes` o, si el nombre no dice la categoría, `Socio pleno · Activo`. */
function feeLabel(concept: BillableConcept): string {
  const name = concept.name ?? 'General';
  return concept.category && concept.category.name !== name
    ? `${name} · ${concept.category.name}`
    : name;
}

/**
 * Selector de la tarifa fija de una inscripción (US-29): las tarifas con su
 * precio vigente, señalando la que se aplicaría sin elegir ninguna.
 */
@Component({
  selector: 'app-fee-select',
  imports: [LucideChevronDown],
  host: {
    class: 'relative block',
    '(document:mousedown)': 'onDocumentMouseDown($event)',
    '(keydown.escape)': 'onEscape($event)',
  },
  template: `
    <button
      type="button"
      aria-haspopup="listbox"
      [id]="inputId()"
      [disabled]="disabled()"
      [attr.aria-expanded]="open()"
      [attr.aria-invalid]="invalid() ? true : null"
      [attr.aria-describedby]="describedBy()"
      class="flex h-10 w-full items-center justify-between gap-3 rounded-md border px-3 text-left text-sm outline-none"
      [class]="
        (disabled()
          ? 'cursor-not-allowed bg-neutral-100 text-neutral-400 '
          : 'cursor-pointer bg-white ' + (selected() ? 'text-neutral-900 ' : 'text-neutral-500 ')) +
        (invalid()
          ? 'border-danger'
          : open()
            ? 'border-neutral-900'
            : 'border-neutral-200 enabled:hover:border-neutral-300 focus-visible:border-neutral-900')
      "
      (click)="toggle()"
      (keydown)="onKey($event)"
    >
      @if (selected(); as concept) {
        <span class="min-w-0 flex-1 truncate">{{ feeLabel(concept) }}</span>
        <span class="flex-none">{{ price(concept) }}</span>
      } @else {
        <span class="truncate">{{ automatic }}</span>
      }
      <svg lucideChevronDown [size]="16" aria-hidden="true" class="flex-none"></svg>
    </button>

    @if (open()) {
      <div
        #panel
        role="listbox"
        aria-label="Tarifas del grupo"
        class="absolute inset-x-0 top-[calc(100%+4px)] z-50 flex max-h-72 flex-col overflow-y-auto rounded-lg border bg-white"
      >
        @for (option of options(); track option?.id ?? 0; let i = $index) {
          <div
            role="option"
            [attr.aria-selected]="(option?.id ?? null) === value()"
            class="flex flex-none cursor-pointer items-baseline justify-between gap-4 border-b border-neutral-100 px-3.5 py-3 text-sm last:border-b-0"
            [class.bg-neutral-100]="active() === i"
            (mouseenter)="active.set(i)"
            (mousedown)="$event.preventDefault()"
            (click)="choose(option)"
          >
            @if (option) {
              <span class="min-w-0 wrap-anywhere">
                {{ feeLabel(option) }}
                @if (option.isApplicable) {
                  <span class="text-xs text-neutral-500">(la que correspondería)</span>
                }
              </span>
              <span
                class="flex-none whitespace-nowrap"
                [class.text-danger]="option.currentPrice === null"
                >{{ price(option) }}</span
              >
            } @else {
              <span class="text-neutral-500">{{ automatic }}</span>
            }
          </div>
        }
      </div>
    }
  `,
})
export class FeeSelect {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly panel = viewChild<ElementRef<HTMLElement>>('panel');

  readonly inputId = input.required<string>();
  /** Las tarifas que se pueden elegir. */
  readonly concepts = input.required<BillableConcept[]>();
  /** `null`: sin tarifa fija. */
  readonly value = input.required<number | null>();
  readonly disabled = input(false);
  readonly invalid = input(false);
  readonly describedBy = input<string | null>(null);
  readonly changed = output<number | null>();

  protected readonly automatic = AUTOMATIC;
  protected readonly feeLabel = feeLabel;
  protected readonly open = signal(false);
  protected readonly active = signal(0);

  /** La primera opción, `null`, es no elegir ninguna. */
  protected readonly options = computed<(BillableConcept | null)[]>(() => [
    null,
    ...this.concepts(),
  ]);
  protected readonly selected = computed(
    () => this.concepts().find((concept) => concept.id === this.value()) ?? null,
  );

  protected price(concept: BillableConcept): string {
    return concept.currentPrice === null ? 'Sin precio' : formatMoney(concept.currentPrice);
  }

  protected toggle(): void {
    if (this.open()) {
      this.open.set(false);
      return;
    }
    this.active.set(this.options().indexOf(this.selected()));
    this.open.set(true);
    // El cuerpo del modal tiene scroll propio: que la lista quede a la vista.
    setTimeout(() => this.panel()?.nativeElement.scrollIntoView?.({ block: 'nearest' }));
  }

  /** Avisa aunque sea la misma: volver a elegir es la respuesta a una tarifa rechazada. */
  protected choose(option: BillableConcept | null): void {
    this.open.set(false);
    this.changed.emit(option?.id ?? null);
  }

  protected onKey(event: KeyboardEvent): void {
    const count = this.options().length;
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      if (!this.open()) {
        this.toggle();
        return;
      }
      const step = event.key === 'ArrowDown' ? 1 : -1;
      this.active.set((this.active() + step + count) % count);
      this.panel()?.nativeElement.children[this.active()]?.scrollIntoView?.({ block: 'nearest' });
    } else if ((event.key === 'Enter' || event.key === ' ') && this.open()) {
      event.preventDefault();
      this.choose(this.options()[this.active()] ?? null);
    }
  }

  /** Cierra solo el selector, no el modal. */
  protected onEscape(event: Event): void {
    if (this.open()) {
      event.stopPropagation();
      this.open.set(false);
    }
  }

  protected onDocumentMouseDown(event: MouseEvent): void {
    if (this.open() && !this.host.nativeElement.contains(event.target as Node)) {
      this.open.set(false);
    }
  }
}
