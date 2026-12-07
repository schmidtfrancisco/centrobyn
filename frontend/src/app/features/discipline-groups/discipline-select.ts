import { Component, ElementRef, computed, inject, input, output, signal } from '@angular/core';
import { LucideCheck, LucideChevronDown, LucidePower } from '@lucide/angular';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { Discipline } from '../disciplines/disciplines.service';

/**
 * Selector de disciplina, cada una con su ícono. Como filtro lleva primero una
 * opción para todas (`allLabel`); sin ella, lo elegido no se puede vaciar. La
 * elegida puede no estar entre las opciones (se desactivó después de elegirla).
 */
@Component({
  selector: 'app-discipline-select',
  imports: [DisciplineIcon, LucideCheck, LucideChevronDown, LucidePower],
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
        @if (selected(); as discipline) {
          <app-discipline-icon [icon]="discipline.icon" [color]="discipline.colorHex" />
        }
        <span
          [id]="labelId() + '-value'"
          class="truncate"
          [class.text-neutral-500]="!selected() && !allLabel()"
          >{{ selected()?.name ?? allLabel() ?? 'Elegí una disciplina' }}</span
        >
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
        class="absolute top-[calc(100%+4px)] left-0 z-50 flex max-h-80 w-max max-w-[360px] min-w-full flex-col overflow-y-auto rounded-lg border bg-white p-1"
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
            @if (option) {
              <app-discipline-icon [icon]="option.icon" [color]="option.colorHex" />
            }
            <span class="min-w-0 flex-1 truncate">{{ option?.name ?? allLabel() }}</span>
            @if (option && !option.isActive) {
              <span
                class="inline-flex flex-none items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold text-neutral-600"
              >
                <svg lucidePower [size]="14" aria-hidden="true"></svg>
                Inactiva
              </span>
            }
            @if (option?.id === selected()?.id) {
              <svg lucideCheck [size]="16" aria-hidden="true" class="flex-none"></svg>
            } @else {
              <span class="w-4 flex-none"></span>
            }
          </div>
        }
        @if (failed()) {
          <div class="px-3 py-2 text-sm text-neutral-500">No pudimos cargar las disciplinas.</div>
        } @else if (options().length === 0) {
          <div class="px-3 py-2 text-sm text-neutral-500">No hay disciplinas activas.</div>
        }
      </div>
    }
  `,
})
export class DisciplineSelect {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  readonly disciplines = input.required<Discipline[]>();
  readonly failed = input(false);
  readonly selected = input.required<Discipline | null>();
  /** Texto de la opción que no elige ninguna; sin él, hay que elegir una. */
  readonly allLabel = input<string | null>(null);
  readonly invalid = input(false);
  readonly labelId = input.required<string>();
  /** `null`: todas; solo con `allLabel`. */
  readonly changed = output<Discipline | null>();
  readonly opened = output<void>();

  protected readonly open = signal(false);
  protected readonly active = signal(0);

  /** `null` es la opción de todas, siempre la primera. */
  protected readonly options = computed<(Discipline | null)[]>(() =>
    this.allLabel() === null ? this.disciplines() : [null, ...this.disciplines()],
  );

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
    this.opened.emit();
    this.revealActive();
  }

  protected choose(option: Discipline | null): void {
    this.open.set(false);
    if (option?.id !== this.selected()?.id) {
      this.changed.emit(option);
    }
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
        this.revealActive();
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
    setTimeout(() =>
      this.host.nativeElement
        .querySelector(`#${this.optionId(this.active())}`)
        ?.scrollIntoView?.({ block: 'nearest' }),
    );
  }
}
