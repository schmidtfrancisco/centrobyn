import { Component, ElementRef, computed, inject, input, output, signal } from '@angular/core';
import {
  LucideCheck,
  LucideChevronDown,
  LucideDynamicIcon,
  LucideLock,
  LucidePower,
  type LucideIcon,
} from '@lucide/angular';

export interface SelectOption {
  id: number;
  label: string;
  /** Dato a la derecha de la opción (por ejemplo, el precio). */
  detail?: string;
  icon?: LucideIcon;
  /** Aclaración debajo del nombre, en la lista. */
  help?: string;
}

/**
 * Select propio (sin el control nativo): un botón con `chevron-down` que abre
 * la lista de opciones debajo. El valor elegido puede no estar entre las
 * opciones (algo configurado que después se desactivó): se muestra con su
 * nombre y el badge de inactivo. Sin opción vacía: lo elegido no se puede vaciar.
 */
@Component({
  selector: 'app-option-select',
  imports: [LucideCheck, LucideChevronDown, LucideDynamicIcon, LucideLock, LucidePower],
  host: {
    class: 'relative block',
    '(document:mousedown)': 'onDocumentMouseDown($event)',
  },
  template: `
    <button
      type="button"
      aria-haspopup="listbox"
      [attr.aria-labelledby]="labelId()"
      [attr.aria-describedby]="describedBy()"
      [attr.aria-expanded]="open()"
      [attr.aria-invalid]="invalid() ? true : null"
      [disabled]="disabled()"
      class="flex h-10 w-full items-center gap-2 rounded-md border px-3 text-left text-sm outline-none"
      [class]="
        disabled()
          ? 'cursor-not-allowed border-neutral-200 bg-neutral-100'
          : invalid()
            ? 'cursor-pointer border-danger bg-white'
            : open()
              ? 'cursor-pointer border-neutral-900 bg-white'
              : 'cursor-pointer border-neutral-200 bg-white hover:border-neutral-300 focus-visible:border-neutral-900'
      "
      (click)="toggle()"
      (keydown)="onKey($event)"
    >
      <span class="flex min-w-0 flex-1 items-center gap-2">
        @if (selectedLabel(); as label) {
          @if (selectedIcon(); as icon) {
            <svg [lucideIcon]="icon" [size]="16" aria-hidden="true" class="flex-none"></svg>
          }
          <span class="truncate" [class]="disabled() ? 'text-neutral-400' : 'text-neutral-900'">
            {{ label }}
          </span>
          @if (inactiveBadge(); as badge) {
            <span
              class="inline-flex items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold whitespace-nowrap text-neutral-600"
            >
              <svg lucidePower [size]="14" aria-hidden="true"></svg>
              {{ badge }}
            </span>
          }
        } @else {
          <span class="text-neutral-400">{{ placeholder() }}</span>
        }
      </span>
      @if (disabled()) {
        <svg lucideLock [size]="16" aria-hidden="true" class="flex-none text-neutral-400"></svg>
      } @else {
        <svg
          lucideChevronDown
          [size]="16"
          aria-hidden="true"
          class="flex-none text-neutral-500"
        ></svg>
      }
    </button>

    @if (open()) {
      <div
        role="listbox"
        [attr.aria-labelledby]="labelId()"
        class="absolute top-11 right-0 z-50 flex max-h-72 flex-col overflow-y-auto rounded-lg border bg-white p-1"
        [class]="wideList() ? 'w-80' : 'left-0'"
      >
        @for (option of options(); track option.id; let i = $index) {
          <div
            role="option"
            [attr.aria-selected]="option.id === value()"
            class="flex min-h-9 flex-none cursor-pointer items-center gap-3 rounded-md px-3 py-1 text-sm"
            [class.bg-neutral-100]="active() === i"
            (mouseenter)="active.set(i)"
            (mousedown)="$event.preventDefault()"
            (click)="choose(option)"
          >
            @if (option.icon; as icon) {
              <svg [lucideIcon]="icon" [size]="16" aria-hidden="true" class="flex-none"></svg>
            }
            <span class="min-w-0 flex-1 truncate">
              {{ option.label }}
              @if (option.help) {
                <span class="block truncate text-xs text-neutral-500">{{ option.help }}</span>
              }
            </span>
            @if (option.detail) {
              <span class="whitespace-nowrap text-neutral-500">{{ option.detail }}</span>
            }
            @if (option.id === value()) {
              <svg lucideCheck [size]="16" aria-hidden="true" class="flex-none"></svg>
            } @else {
              <span class="w-4 flex-none"></span>
            }
          </div>
        } @empty {
          <div class="px-3 py-2 text-sm text-neutral-500">{{ emptyText() }}</div>
        }
      </div>
    }
  `,
})
export class OptionSelect {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  readonly options = input.required<SelectOption[]>();
  readonly value = input<number | null>(null);
  /** Nombre de lo elegido cuando no está entre las opciones. */
  readonly currentLabel = input<string | null>(null);
  /** "Inactiva" / "Inactivo" si lo elegido está desactivado; `null` si no. */
  readonly inactiveBadge = input<string | null>(null);
  readonly placeholder = input('Elegí una opción');
  readonly emptyText = input('No hay opciones para elegir.');
  readonly labelId = input.required<string>();
  readonly describedBy = input<string | null>(null);
  readonly disabled = input(false);
  readonly invalid = input(false);
  /** La lista más ancha que el campo, para nombres que no entran en uno angosto. */
  readonly wideList = input(false);
  readonly changed = output<number>();

  protected readonly open = signal(false);
  protected readonly active = signal(-1);

  protected readonly selectedLabel = computed(
    () => this.options().find((o) => o.id === this.value())?.label ?? this.currentLabel(),
  );

  protected readonly selectedIcon = computed(
    () => this.options().find((o) => o.id === this.value())?.icon,
  );

  protected toggle(): void {
    if (this.open()) {
      this.open.set(false);
    } else {
      this.active.set(this.options().findIndex((o) => o.id === this.value()));
      this.open.set(true);
    }
  }

  protected choose(option: SelectOption): void {
    this.open.set(false);
    if (option.id !== this.value()) {
      this.changed.emit(option.id);
    }
  }

  protected onKey(event: KeyboardEvent): void {
    const count = this.options().length;
    if (event.key === 'Escape' && this.open()) {
      event.preventDefault();
      event.stopPropagation();
      this.open.set(false);
    } else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      if (!this.open()) {
        this.toggle();
      } else if (count > 0) {
        const step = event.key === 'ArrowDown' ? 1 : -1;
        this.active.set((this.active() + step + count) % count);
        setTimeout(() => this.showActive());
      }
    } else if ((event.key === 'Enter' || event.key === ' ') && this.open()) {
      event.preventDefault();
      const option = this.options()[this.active()];
      if (option) {
        this.choose(option);
      } else {
        this.open.set(false);
      }
    }
  }

  /** Con muchas opciones, la activa puede quedar fuera de lo que se ve. */
  private showActive(): void {
    this.host.nativeElement
      .querySelectorAll('[role="option"]')
      [this.active()]?.scrollIntoView?.({ block: 'nearest' });
  }

  protected onDocumentMouseDown(event: MouseEvent): void {
    if (this.open() && !this.host.nativeElement.contains(event.target as Node)) {
      this.open.set(false);
    }
  }
}
