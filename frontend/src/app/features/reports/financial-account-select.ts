import { Component, ElementRef, computed, inject, input, output, signal } from '@angular/core';
import { LucideCheck, LucideChevronDown, LucideDynamicIcon, LucidePower } from '@lucide/angular';
import {
  FINANCIAL_ACCOUNT_TYPES,
  FinancialAccount,
} from '../financial-accounts/financial-accounts.service';

/**
 * Elige una sola cuenta financiera, entre todas, activas e inactivas. Cada opción
 * lleva el círculo de su tipo, como en «Cuentas financieras»; la elegida, un check.
 */
@Component({
  selector: 'app-financial-account-select',
  imports: [LucideCheck, LucideChevronDown, LucideDynamicIcon, LucidePower],
  host: {
    class: 'relative block',
    '(document:mousedown)': 'onDocumentMouseDown($event)',
  },
  template: `
    <button
      type="button"
      id="financial-account-select"
      aria-haspopup="listbox"
      [disabled]="disabled()"
      [attr.aria-labelledby]="labelId() + ' financial-account-select'"
      [attr.aria-expanded]="open() && !disabled()"
      class="flex h-10 w-full cursor-pointer items-center justify-between gap-2 rounded-md border bg-white px-3 text-left text-sm outline-none focus-visible:border-neutral-900 disabled:cursor-not-allowed disabled:bg-neutral-100 disabled:text-neutral-400"
      [class]="
        open() && !disabled()
          ? 'border-neutral-900'
          : 'border-neutral-200 enabled:hover:border-neutral-300'
      "
      (click)="toggle()"
      (keydown)="onKey($event)"
    >
      @if (chosen(); as account) {
        @let type = types[account.accountType];
        <span class="flex min-w-0 items-center gap-2">
          <span
            class="flex size-6 flex-none items-center justify-center rounded-full"
            [class]="type.color"
            [title]="type.label"
          >
            <svg [lucideIcon]="type.icon" [size]="14" aria-hidden="true"></svg>
          </span>
          <span class="truncate">{{ account.name }}</span>
        </span>
      } @else {
        <span class="truncate text-neutral-400">Elegí una cuenta</span>
      }
      <svg
        lucideChevronDown
        [size]="16"
        aria-hidden="true"
        class="flex-none text-neutral-500"
      ></svg>
    </button>

    @if (open() && !disabled()) {
      <div
        role="listbox"
        [attr.aria-labelledby]="labelId()"
        class="absolute top-[calc(100%+4px)] left-0 z-50 flex max-h-72 w-[330px] flex-col overflow-y-auto rounded-lg border bg-white p-1"
      >
        @switch (status()) {
          @case ('loading') {
            <p role="status" class="px-3 py-2 text-sm text-neutral-500">
              Cargando las cuentas financieras…
            </p>
          }
          @case ('error') {
            <div role="alert" class="flex flex-col items-start gap-2 px-3 py-2 text-sm">
              <span class="text-danger">No pudimos cargar las cuentas financieras.</span>
              <button
                type="button"
                class="cursor-pointer font-semibold hover:underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
                (click)="retry.emit()"
              >
                Reintentar
              </button>
            </div>
          }
          @default {
            @for (account of sorted(); track account.id; let i = $index) {
              @let type = types[account.accountType];
              <div
                role="option"
                [attr.aria-selected]="account.id === value()"
                class="flex h-11 flex-none cursor-pointer items-center gap-2 rounded-md px-3 text-sm"
                [class.bg-neutral-100]="active() === i"
                (mouseenter)="active.set(i)"
                (mousedown)="$event.preventDefault()"
                (click)="choose(account.id)"
              >
                <span
                  class="flex size-7 flex-none items-center justify-center rounded-full"
                  [class]="type.color"
                  [title]="type.label"
                >
                  <svg [lucideIcon]="type.icon" [size]="16" aria-hidden="true"></svg>
                </span>
                <span class="min-w-0 truncate" [title]="account.name">{{ account.name }}</span>
                @if (!account.isActive) {
                  <span
                    class="inline-flex flex-none items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold text-neutral-600"
                  >
                    <svg lucidePower [size]="14" aria-hidden="true"></svg>
                    Inactiva
                  </span>
                }
                <span class="flex-1"></span>
                @if (account.id === value()) {
                  <svg lucideCheck [size]="16" aria-hidden="true" class="flex-none"></svg>
                }
              </div>
            } @empty {
              <p class="px-3 py-2 text-sm text-neutral-500">No hay cuentas financieras.</p>
            }
          }
        }
      </div>
    }
  `,
})
export class FinancialAccountSelect {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  protected readonly types = FINANCIAL_ACCOUNT_TYPES;

  /** Todas las cuentas financieras, activas e inactivas. */
  readonly accounts = input.required<FinancialAccount[]>();
  readonly status = input.required<'loading' | 'ready' | 'error'>();
  readonly value = input.required<number | null>();
  readonly labelId = input.required<string>();
  readonly disabled = input(false);

  readonly changed = output<number>();
  readonly retry = output<void>();

  protected readonly open = signal(false);
  protected readonly active = signal(-1);

  protected readonly sorted = computed(() =>
    [...this.accounts()].sort((a, b) => a.name.localeCompare(b.name, 'es')),
  );
  protected readonly chosen = computed(
    () => this.accounts().find((account) => account.id === this.value()) ?? null,
  );

  protected toggle(): void {
    if (this.open()) {
      this.open.set(false);
    } else {
      this.active.set(this.sorted().findIndex((account) => account.id === this.value()));
      this.open.set(true);
    }
  }

  protected choose(id: number): void {
    this.open.set(false);
    if (id !== this.value()) {
      this.changed.emit(id);
    }
  }

  protected onKey(event: KeyboardEvent): void {
    const count = this.sorted().length;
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
      const account = this.sorted()[this.active()];
      if (account) {
        this.choose(account.id);
      } else {
        this.open.set(false);
      }
    }
  }

  /** Con muchas cuentas, la activa puede quedar fuera de lo que se ve. */
  private showActive(): void {
    this.host.nativeElement
      .querySelectorAll('[role="option"]')
      [this.active()]?.scrollIntoView?.({ block: 'nearest' });
  }

  /** Un clic fuera del selector lo cierra. */
  protected onDocumentMouseDown(event: MouseEvent): void {
    if (this.open() && !this.host.nativeElement.contains(event.target as Node)) {
      this.open.set(false);
    }
  }
}
