import { Component, ElementRef, computed, inject, input, output, signal } from '@angular/core';
import { LucideCheck, LucideChevronDown, LucideDynamicIcon, LucidePower } from '@lucide/angular';
import {
  FINANCIAL_ACCOUNT_TYPES,
  FinancialAccount,
} from '../financial-accounts/financial-accounts.service';

/**
 * Filtro de cuentas financieras de los reportes: una lista simple, sin árbol, con
 * todas las cuentas, activas e inactivas, donde se tildan una o varias. Cada tilde
 * se aplica en el momento; qué queda elegido lo decide quien lo usa.
 */
@Component({
  selector: 'app-financial-account-filter',
  imports: [LucideCheck, LucideChevronDown, LucideDynamicIcon, LucidePower],
  host: {
    class: 'relative block',
    '(document:mousedown)': 'onDocumentMouseDown($event)',
    '(keydown.escape)': 'close()',
  },
  template: `
    <button
      type="button"
      id="financial-account-filter"
      [attr.aria-labelledby]="labelId() + ' financial-account-filter'"
      [attr.aria-expanded]="open()"
      class="flex h-10 w-full cursor-pointer items-center justify-between gap-2 rounded-md border bg-white px-3 text-left text-sm focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
      [class]="open() ? 'border-neutral-900' : 'border-neutral-200 hover:border-neutral-300'"
      (click)="toggle()"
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
        class="absolute top-[calc(100%+4px)] left-0 z-50 flex w-[330px] flex-col overflow-hidden rounded-lg border bg-white"
      >
        <div
          role="group"
          [attr.aria-labelledby]="labelId()"
          class="flex max-h-72 flex-col overflow-y-auto py-1"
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
              @for (account of sorted(); track account.id) {
                @let checked = selected().includes(account.id);
                @let type = types[account.accountType];
                <button
                  type="button"
                  role="checkbox"
                  [attr.aria-checked]="checked"
                  class="flex h-11 w-full flex-none cursor-pointer items-center gap-2 px-3 text-left text-sm hover:bg-neutral-100 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900"
                  (click)="toggled.emit(account.id)"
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
                  <span
                    class="flex size-7 flex-none items-center justify-center rounded-full"
                    [class]="type.color"
                    [title]="type.label"
                  >
                    <svg [lucideIcon]="type.icon" [size]="16" aria-hidden="true"></svg>
                  </span>
                  <span class="truncate" [title]="account.name">{{ account.name }}</span>
                  @if (!account.isActive) {
                    <span
                      class="inline-flex flex-none items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold text-neutral-600"
                    >
                      <svg lucidePower [size]="14" aria-hidden="true"></svg>
                      Inactiva
                    </span>
                  }
                </button>
              } @empty {
                <p class="px-3 py-2 text-sm text-neutral-500">No hay cuentas financieras.</p>
              }
            }
          }
        </div>
        <div class="border-t px-3 py-2">
          <button
            type="button"
            class="h-10 rounded-md border bg-white px-4 text-sm font-semibold focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900 enabled:cursor-pointer enabled:hover:bg-neutral-100 disabled:cursor-not-allowed disabled:opacity-50"
            [disabled]="selected().length === 0"
            (click)="cleared.emit()"
          >
            Limpiar
          </button>
        </div>
      </div>
    }
  `,
})
export class FinancialAccountFilter {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  protected readonly types = FINANCIAL_ACCOUNT_TYPES;

  /** Todas las cuentas financieras, activas e inactivas. */
  readonly accounts = input.required<FinancialAccount[]>();
  readonly status = input.required<'loading' | 'ready' | 'error'>();
  readonly selected = input.required<readonly number[]>();
  /** Lo que dice el campo: todas, el nombre de la única elegida o cuántas son. */
  readonly summary = input.required<string>();
  readonly labelId = input.required<string>();

  readonly toggled = output<number>();
  readonly cleared = output<void>();
  readonly retry = output<void>();

  protected readonly open = signal(false);
  protected readonly sorted = computed(() =>
    [...this.accounts()].sort((a, b) => a.name.localeCompare(b.name, 'es')),
  );

  protected toggle(): void {
    this.open.update((open) => !open);
  }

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
