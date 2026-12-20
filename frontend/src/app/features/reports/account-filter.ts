import { Component, ElementRef, computed, inject, input, output, signal } from '@angular/core';
import { LucideCheck, LucideChevronDown, LucidePower, LucideSearch } from '@lucide/angular';
import { Account, AccountType } from '../accounts/accounts.service';
import { RESULT_ACCOUNT_TYPES, resultAccountOptions } from './result-account-options';

/**
 * Filtro de cuentas del plan de los reportes: el árbol con buscador, donde se
 * tildan una o varias cuentas imputables de los tipos que se piden (de ingreso y
 * de gasto, si no se dice). Cada tilde se aplica en el
 * momento; qué queda elegido lo decide quien lo usa.
 */
@Component({
  selector: 'app-account-filter',
  imports: [LucideCheck, LucideChevronDown, LucidePower, LucideSearch],
  host: {
    class: 'relative block',
    '(document:mousedown)': 'onDocumentMouseDown($event)',
    '(keydown.escape)': 'close()',
  },
  template: `
    <button
      type="button"
      id="account-filter"
      [attr.aria-labelledby]="labelId() + ' account-filter'"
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
        class="absolute top-[calc(100%+4px)] left-0 z-50 flex w-[440px] flex-col overflow-hidden rounded-lg border bg-white"
      >
        <div class="relative border-b p-2">
          <svg
            lucideSearch
            [size]="16"
            aria-hidden="true"
            class="pointer-events-none absolute top-5 left-5 text-neutral-500"
          ></svg>
          <input
            #searchInput
            type="text"
            autocomplete="off"
            aria-label="Buscar cuenta por número o nombre"
            placeholder="Buscar por número o nombre"
            class="h-10 w-full rounded-md border border-neutral-200 bg-white pr-3 pl-9 text-sm outline-none placeholder:text-neutral-400 hover:border-neutral-300 focus:border-neutral-900"
            [value]="search()"
            (input)="search.set(searchInput.value)"
          />
        </div>
        <div
          role="group"
          [attr.aria-labelledby]="labelId()"
          class="flex h-64 flex-col overflow-y-auto py-0.5"
        >
          @switch (status()) {
            @case ('loading') {
              <p role="status" class="px-3 py-2 text-sm text-neutral-500">
                Cargando el plan de cuentas…
              </p>
            }
            @case ('error') {
              <div role="alert" class="flex flex-col items-start gap-2 px-3 py-2 text-sm">
                <span class="text-danger">No pudimos cargar las cuentas.</span>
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
              @for (option of options(); track option.account.id) {
                @if (option.selectable) {
                  @let checked = selected().includes(option.account.id);
                  <button
                    type="button"
                    role="checkbox"
                    [attr.aria-checked]="checked"
                    class="flex h-9 w-full flex-none cursor-pointer items-center gap-2 pr-3 text-left text-sm hover:bg-neutral-100 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900"
                    [style.padding-left.px]="12 + option.depth * 16"
                    (click)="toggled.emit(option.account.id)"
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
                    <span class="flex-none text-neutral-500">{{ option.account.numberCode }}</span>
                    <span class="truncate" [title]="option.account.name">{{
                      option.account.name
                    }}</span>
                    @if (!option.account.isActive) {
                      <span
                        class="inline-flex flex-none items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold text-neutral-600"
                      >
                        <svg lucidePower [size]="14" aria-hidden="true"></svg>
                        Inactiva
                      </span>
                    }
                  </button>
                } @else {
                  <div
                    class="flex h-9 flex-none items-center gap-2 pr-3 text-sm text-neutral-400"
                    [style.padding-left.px]="12 + option.depth * 16"
                  >
                    <span class="flex-none">{{ option.account.numberCode }}</span>
                    <span class="truncate">{{ option.account.name }}</span>
                  </div>
                }
              } @empty {
                <p class="px-3 py-2 text-sm text-neutral-500">
                  {{
                    search().trim()
                      ? 'Ninguna cuenta coincide con la búsqueda.'
                      : emptyPlanMessage()
                  }}
                </p>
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
export class AccountFilter {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  /** El plan de cuentas completo. */
  readonly accounts = input.required<Account[]>();
  readonly status = input.required<'loading' | 'ready' | 'error'>();
  readonly selected = input.required<readonly number[]>();
  /** Lo que dice el campo: todas, el nombre de la única elegida o cuántas son. */
  readonly summary = input.required<string>();
  readonly labelId = input.required<string>();
  /** Qué cuentas se pueden tildar. */
  readonly accountTypes = input<readonly AccountType[]>(RESULT_ACCOUNT_TYPES);

  readonly toggled = output<number>();
  readonly cleared = output<void>();
  readonly retry = output<void>();

  protected readonly open = signal(false);
  protected readonly search = signal('');
  protected readonly options = computed(() =>
    resultAccountOptions(this.accounts(), this.search(), this.accountTypes()),
  );
  protected readonly emptyPlanMessage = computed(() =>
    this.accountTypes().includes('EXPENSE')
      ? 'No hay cuentas de ingreso ni de gasto en el plan.'
      : 'No hay cuentas de ingreso en el plan.',
  );

  protected toggle(): void {
    this.search.set('');
    this.open.update((open) => !open);
    if (this.open()) {
      setTimeout(() => this.host.nativeElement.querySelector('input')?.focus());
    }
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
