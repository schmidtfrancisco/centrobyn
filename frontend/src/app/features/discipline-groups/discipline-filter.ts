import { Component, ElementRef, computed, inject, input, output, signal } from '@angular/core';
import { LucideCheck, LucideChevronDown, LucidePower } from '@lucide/angular';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { Discipline } from '../disciplines/disciplines.service';

/** Filtro por disciplina: «Todas» y cada disciplina con su ícono. */
@Component({
  selector: 'app-discipline-filter',
  imports: [DisciplineIcon, LucideCheck, LucideChevronDown, LucidePower],
  host: { class: 'flex w-[220px] flex-none flex-col gap-1.5' },
  template: `
    <div id="discipline-filter-label" class="text-xs font-semibold text-neutral-500">
      Disciplina
    </div>
    <div class="relative">
      <button
        type="button"
        aria-haspopup="listbox"
        aria-labelledby="discipline-filter-label discipline-filter-value"
        [attr.aria-expanded]="open()"
        [attr.aria-activedescendant]="open() ? 'discipline-filter-' + active() : null"
        class="flex h-10 w-full cursor-pointer items-center justify-between gap-2 rounded-md border bg-white px-3 text-left text-sm outline-none"
        [class]="
          open()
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
          <span id="discipline-filter-value" class="truncate">{{
            selected()?.name ?? 'Todas'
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
          aria-labelledby="discipline-filter-label"
          class="absolute top-[calc(100%+4px)] left-0 z-50 flex max-h-80 w-max max-w-[360px] min-w-full flex-col overflow-y-auto rounded-lg border bg-white p-1"
          (mousedown)="$event.preventDefault()"
        >
          @for (option of options(); track option?.id; let i = $index) {
            <div
              role="option"
              [id]="'discipline-filter-' + i"
              [attr.aria-selected]="(option?.id ?? null) === value()"
              class="flex h-9 flex-none cursor-pointer items-center gap-2 rounded-md px-3 text-sm"
              [class.bg-neutral-100]="active() === i"
              (mouseenter)="active.set(i)"
              (click)="choose(option)"
            >
              @if (option) {
                <app-discipline-icon [icon]="option.icon" [color]="option.colorHex" />
              }
              <span class="min-w-0 flex-1 truncate">{{ option?.name ?? 'Todas' }}</span>
              @if (option && !option.isActive) {
                <span
                  class="inline-flex flex-none items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold text-neutral-600"
                >
                  <svg lucidePower [size]="14" aria-hidden="true"></svg>
                  Inactiva
                </span>
              }
              @if ((option?.id ?? null) === value()) {
                <svg lucideCheck [size]="16" aria-hidden="true" class="flex-none"></svg>
              } @else {
                <span class="w-4 flex-none"></span>
              }
            </div>
          }
          @if (failed()) {
            <div class="px-3 py-2 text-sm text-neutral-500">No pudimos cargar las disciplinas.</div>
          }
        </div>
      }
    </div>
  `,
})
export class DisciplineFilter {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  readonly disciplines = input.required<Discipline[]>();
  readonly failed = input(false);
  /** `null`: todas. */
  readonly value = input.required<number | null>();
  readonly changed = output<number | null>();
  readonly opened = output<void>();

  protected readonly open = signal(false);
  protected readonly active = signal(0);

  /** `null` es «Todas», siempre la primera. */
  protected readonly options = computed<(Discipline | null)[]>(() => [null, ...this.disciplines()]);
  protected readonly selected = computed(
    () => this.disciplines().find((d) => d.id === this.value()) ?? null,
  );

  protected toggle(): void {
    if (this.open()) {
      this.open.set(false);
      return;
    }
    const index = this.options().findIndex((option) => (option?.id ?? null) === this.value());
    this.active.set(Math.max(0, index));
    this.open.set(true);
    this.opened.emit();
    this.revealActive();
  }

  protected choose(option: Discipline | null): void {
    this.open.set(false);
    const id = option?.id ?? null;
    if (id !== this.value()) {
      this.changed.emit(id);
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
      const step = event.key === 'ArrowDown' ? 1 : -1;
      this.active.set((this.active() + step + count) % count);
      this.revealActive();
    } else if (this.open() && (event.key === 'Enter' || event.key === ' ')) {
      event.preventDefault();
      this.choose(this.options()[this.active()] ?? null);
    } else if (event.key === 'Escape') {
      this.open.set(false);
    }
  }

  /** Que la opción marcada con el teclado quede a la vista. */
  private revealActive(): void {
    setTimeout(() =>
      this.host.nativeElement
        .querySelector(`#discipline-filter-${this.active()}`)
        ?.scrollIntoView?.({ block: 'nearest' }),
    );
  }
}
