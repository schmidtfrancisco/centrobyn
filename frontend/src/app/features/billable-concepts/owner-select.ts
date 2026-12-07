import { Component, ElementRef, computed, inject, input, output, signal } from '@angular/core';
import { LucideCheck, LucideChevronDown } from '@lucide/angular';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';

/** Un grupo o una categoría para elegir. */
export interface OwnerOption {
  id: number;
  label: string;
  /** Solo los grupos: el ícono y el color de su disciplina. */
  icon?: string;
  colorHex?: string;
}

/**
 * Selector del grupo o la categoría de un concepto. Con `emptyLabel` lleva
 * primero una opción que no elige ninguno. El elegido puede no estar entre las
 * opciones (se desactivó después de elegirlo).
 */
@Component({
  selector: 'app-owner-select',
  imports: [DisciplineIcon, LucideCheck, LucideChevronDown],
  host: { class: 'relative block' },
  template: `
    <button
      type="button"
      aria-haspopup="listbox"
      [attr.aria-labelledby]="labelId() + ' ' + labelId() + '-value'"
      [attr.aria-expanded]="open()"
      [attr.aria-activedescendant]="open() && options().length ? optionId(active()) : null"
      [attr.aria-invalid]="invalid() ? true : null"
      class="flex h-10 w-full cursor-pointer items-center justify-between gap-2 rounded-md border bg-white px-3 text-left text-sm outline-none"
      [class]="
        invalid()
          ? 'border-danger'
          : open()
            ? 'border-neutral-900'
            : 'border-neutral-200 hover:border-neutral-300 focus-visible:border-neutral-900'
      "
      (click)="toggle()"
      (keydown)="onKey($event)"
      (blur)="open.set(false)"
    >
      <span class="flex min-w-0 items-center gap-2">
        @if (selected()?.icon; as icon) {
          <app-discipline-icon [icon]="icon" [color]="selected()?.colorHex ?? null" />
        }
        <span [id]="labelId() + '-value'" class="truncate" [class.text-neutral-500]="!selected()">{{
          selected()?.label ?? emptyLabel() ?? placeholder()
        }}</span>
      </span>
      <svg
        lucideChevronDown
        [size]="16"
        aria-hidden="true"
        class="flex-none text-neutral-500"
      ></svg>
    </button>

    @if (open()) {
      <!-- El mousedown no le saca el foco al botón: si lo perdiera, la lista se cerraría. -->
      <div
        role="listbox"
        [attr.aria-labelledby]="labelId()"
        class="absolute inset-x-0 z-50 flex max-h-52 flex-col overflow-y-auto rounded-lg border bg-white p-1"
        [class]="opensUp() ? 'bottom-[calc(100%+4px)]' : 'top-[calc(100%+4px)]'"
        (mousedown)="$event.preventDefault()"
      >
        @for (option of options(); track option?.id; let i = $index) {
          <div
            role="option"
            [id]="optionId(i)"
            [attr.aria-selected]="option?.id === selected()?.id"
            class="flex h-9 flex-none cursor-pointer items-center gap-2 rounded-md px-3 text-sm"
            [class.bg-neutral-100]="active() === i"
            (mouseenter)="active.set(i)"
            (click)="choose(option)"
          >
            @if (option?.icon; as icon) {
              <app-discipline-icon [icon]="icon" [color]="option?.colorHex ?? null" />
            }
            <span class="min-w-0 flex-1 truncate" [class.text-neutral-500]="!option">{{
              option?.label ?? emptyLabel()
            }}</span>
            @if (option?.id === selected()?.id) {
              <svg lucideCheck [size]="16" aria-hidden="true" class="flex-none"></svg>
            }
          </div>
        }
        @if (message(); as message) {
          <div class="px-3 py-2 text-sm text-neutral-500">{{ message }}</div>
        }
      </div>
    }
  `,
})
export class OwnerSelect {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  readonly owners = input.required<OwnerOption[]>();
  readonly status = input.required<'loading' | 'ready' | 'error'>();
  readonly selected = input.required<OwnerOption | null>();
  readonly labelId = input.required<string>();
  /** Lo que se ve mientras no hay nada elegido, si hay que elegir. */
  readonly placeholder = input('');
  /** Texto de la opción que no elige ninguno; sin él, hay que elegir uno. */
  readonly emptyLabel = input<string | null>(null);
  /** Lo que se lee si no hay ninguno para elegir. */
  readonly noneText = input.required<string>();
  readonly invalid = input(false);
  /** Para el último campo del formulario: la lista no entra hacia abajo. */
  readonly opensUp = input(false);
  /** `null`: ninguno; solo con `emptyLabel`. */
  readonly chosen = output<OwnerOption | null>();

  protected readonly open = signal(false);
  protected readonly active = signal(0);

  /** `null` es la opción que no elige ninguno, siempre la primera. */
  protected readonly options = computed<(OwnerOption | null)[]>(() =>
    this.emptyLabel() === null ? this.owners() : [null, ...this.owners()],
  );

  protected readonly message = computed(() => {
    switch (this.status()) {
      case 'loading':
        return 'Cargando…';
      case 'error':
        return 'No pudimos cargar las opciones. Cerrá y volvé a abrir el formulario.';
      default:
        return this.owners().length ? null : this.noneText();
    }
  });

  protected optionId(index: number): string {
    return `${this.labelId()}-option-${index}`;
  }

  protected toggle(): void {
    if (this.open()) {
      this.open.set(false);
      return;
    }
    const index = this.options().findIndex((option) => option?.id === this.selected()?.id);
    this.active.set(Math.max(0, index));
    this.open.set(true);
    setTimeout(() => {
      this.host.nativeElement
        .querySelector('[role="listbox"]')
        ?.scrollIntoView?.({ block: 'nearest' });
      this.revealActive();
    });
  }

  protected choose(option: OwnerOption | null): void {
    this.open.set(false);
    this.chosen.emit(option);
  }

  protected onKey(event: KeyboardEvent): void {
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      if (!this.open()) {
        this.toggle();
        return;
      }
      const count = this.options().length;
      if (count > 0) {
        const step = event.key === 'ArrowDown' ? 1 : -1;
        this.active.set((this.active() + step + count) % count);
        setTimeout(() => this.revealActive());
      }
    } else if (this.open() && (event.key === 'Enter' || event.key === ' ')) {
      event.preventDefault();
      const option = this.options()[this.active()];
      if (option === undefined) {
        this.open.set(false);
      } else {
        this.choose(option);
      }
    } else if (this.open() && event.key === 'Escape') {
      // Cierra solo la lista, no el modal que la contiene.
      event.stopPropagation();
      this.open.set(false);
    }
  }

  /** Que la opción marcada con el teclado quede a la vista. */
  private revealActive(): void {
    this.host.nativeElement
      .querySelector(`#${this.optionId(this.active())}`)
      ?.scrollIntoView?.({ block: 'nearest' });
  }
}
