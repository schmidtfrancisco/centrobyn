import { Component, ElementRef, computed, input, output, signal, viewChild } from '@angular/core';
import { LucideCheck, LucideChevronDown, LucideSearch } from '@lucide/angular';
import { Account, AccountType } from '../accounts/accounts.service';
import { planAccountOptions } from '../financial-accounts/plan-account-options';

/** Id de la opción «Sin asignar» (las cuentas reales empiezan en 1). */
const NONE = 0;

/**
 * Selector de la cuenta de ingresos: el árbol del plan con buscador. Solo se
 * eligen las cuentas de ingreso, activas e imputables; las que agrupan se ven
 * deshabilitadas. Se abre hacia arriba: va al final del formulario.
 */
@Component({
  selector: 'app-income-account-select',
  imports: [LucideCheck, LucideChevronDown, LucideSearch],
  host: {
    class: 'relative block',
    '(document:mousedown)': 'onDocumentMouseDown($event)',
    '(keydown.escape)': 'onEscape($event)',
  },
  template: `
    <button
      #trigger
      type="button"
      aria-haspopup="listbox"
      [disabled]="disabled()"
      [attr.aria-labelledby]="labelId()"
      [attr.aria-expanded]="open()"
      [attr.aria-invalid]="invalid() ? true : null"
      class="flex h-10 w-full cursor-pointer items-center justify-between gap-2 rounded-md border bg-white px-3 text-left text-sm outline-none disabled:cursor-default disabled:bg-neutral-50"
      [class]="
        invalid()
          ? 'border-danger'
          : open()
            ? 'border-neutral-900'
            : 'border-neutral-200 hover:border-neutral-300 focus-visible:border-neutral-900'
      "
      (click)="toggle()"
    >
      @if (selected(); as account) {
        <span class="flex min-w-0 gap-1.5">
          <span class="flex-none text-neutral-500">{{ account.numberCode }}</span>
          <span class="truncate">{{ account.name }}</span>
        </span>
      } @else {
        <span class="text-neutral-500">{{ placeholder() }}</span>
      }
      <svg
        lucideChevronDown
        [size]="16"
        aria-hidden="true"
        class="flex-none text-neutral-500"
      ></svg>
    </button>

    @if (open()) {
      <div
        #panel
        class="absolute inset-x-0 z-50 flex flex-col rounded-lg border bg-white"
        [class]="openBelow() ? 'top-11' : 'bottom-[calc(100%+4px)]'"
      >
        <div class="relative border-b p-1">
          <svg
            lucideSearch
            [size]="16"
            aria-hidden="true"
            class="pointer-events-none absolute top-3.5 left-4 text-neutral-500"
          ></svg>
          <input
            #searchInput
            type="text"
            role="combobox"
            aria-label="Buscar cuenta"
            aria-controls="income-account-options"
            aria-expanded="true"
            autocomplete="off"
            placeholder="Buscar cuenta…"
            class="h-9 w-full bg-transparent pr-3 pl-9 text-sm outline-none placeholder:text-neutral-400"
            [attr.aria-activedescendant]="
              activeId() === null ? null : 'income-account-' + activeId()
            "
            [value]="search()"
            (input)="onSearch(searchInput.value)"
            (keydown)="onKey($event)"
          />
        </div>
        <div
          id="income-account-options"
          role="listbox"
          [attr.aria-labelledby]="labelId()"
          class="flex flex-col overflow-y-auto p-1"
          [class]="compact() ? 'max-h-35' : 'max-h-60'"
        >
          @if (showNone()) {
            <div
              role="option"
              [id]="'income-account-' + none"
              [attr.aria-selected]="selected() === null"
              class="flex h-9 flex-none cursor-pointer items-center gap-2 rounded-md px-3 text-sm"
              [class.bg-neutral-100]="activeId() === none"
              (mouseenter)="activeId.set(none)"
              (click)="choose(none)"
            >
              <span class="flex-1 text-neutral-500">Sin asignar</span>
              @if (selected() === null) {
                <svg lucideCheck [size]="16" aria-hidden="true" class="flex-none"></svg>
              }
            </div>
          }
          @if (status() === 'loading') {
            <div class="px-3 py-2 text-sm text-neutral-500">Cargando el plan de cuentas…</div>
          } @else {
            @for (option of options(); track option.account.id) {
              @if (option.selectable) {
                <div
                  role="option"
                  [id]="'income-account-' + option.account.id"
                  [attr.aria-selected]="option.account.id === selected()?.id"
                  class="flex h-9 flex-none cursor-pointer items-center gap-1.5 rounded-md pr-3 text-sm"
                  [class.bg-neutral-100]="option.account.id === activeId()"
                  [style.padding-left.px]="12 + option.depth * 16"
                  (mouseenter)="activeId.set(option.account.id)"
                  (click)="choose(option.account.id)"
                >
                  <span class="flex-none text-neutral-500">{{ option.account.numberCode }}</span>
                  <span class="flex-1 truncate">{{ option.account.name }}</span>
                  @if (option.account.id === selected()?.id) {
                    <svg lucideCheck [size]="16" aria-hidden="true" class="flex-none"></svg>
                  }
                </div>
              } @else {
                <div
                  role="option"
                  aria-disabled="true"
                  aria-selected="false"
                  class="flex h-9 flex-none cursor-default items-center gap-1.5 pr-3 text-sm text-neutral-400"
                  [style.padding-left.px]="12 + option.depth * 16"
                >
                  <span class="flex-none">{{ option.account.numberCode }}</span>
                  <span class="truncate">{{ option.account.name }}</span>
                </div>
              }
            } @empty {
              <div class="p-3 text-sm text-neutral-500">
                {{
                  search().trim()
                    ? 'Ninguna cuenta coincide con la búsqueda.'
                    : emptyMessage()
                }}
              </div>
            }
          }
        </div>
      </div>
    }
  `,
})
export class IncomeAccountSelect {
  /** El plan de cuentas completo. */
  readonly accounts = input.required<Account[]>();
  readonly status = input.required<'loading' | 'ready' | 'error'>();
  /** La cuenta elegida, que puede haber dejado de estar disponible. */
  readonly selected = input.required<{ id: number; numberCode: string; name: string } | null>();
  readonly invalid = input(false);
  /** Lo que se ve mientras no hay una cuenta elegida. */
  readonly placeholder = input('Sin asignar');
  readonly labelId = input.required<string>();
  /** En un formulario corto: una lista más baja, para que entre arriba del campo. */
  readonly compact = input(false);
  readonly accountType = input<AccountType>('INCOME');
  readonly allowNone = input(true);
  readonly openBelow = input(false);
  readonly emptyMessage = input('No hay cuentas de ingreso imputables y activas en el plan.');
  readonly disabled = input(false);

  /** `null`: sin asignar. */
  readonly chosen = output<number | null>();

  protected readonly none = NONE;

  private readonly trigger = viewChild.required<ElementRef<HTMLElement>>('trigger');
  private readonly panel = viewChild<ElementRef<HTMLElement>>('panel');
  private readonly searchInput = viewChild<ElementRef<HTMLInputElement>>('searchInput');

  protected readonly open = signal(false);
  protected readonly search = signal('');
  protected readonly activeId = signal<number | null>(null);

  protected readonly options = computed(() =>
    planAccountOptions(
      this.accounts(),
      this.search(),
      (account) => account.isActive && account.isPostable && account.accountType === this.accountType(),
    ),
  );

  /** «Sin asignar» se ofrece salvo que la búsqueda no coincida con ella. */
  protected readonly showNone = computed(() =>
    this.allowNone() && 'sin asignar'.includes(this.search().trim().toLowerCase()),
  );

  private readonly selectableIds = computed(() => [
    ...(this.showNone() ? [NONE] : []),
    ...this.options()
      .filter((option) => option.selectable)
      .map((option) => option.account.id),
  ]);

  protected toggle(): void {
    if (this.open()) {
      this.open.set(false);
      return;
    }
    this.search.set('');
    this.activeId.set(this.selected()?.id ?? this.selectableIds()[0] ?? null);
    this.open.set(true);
    setTimeout(() => {
      this.panel()?.nativeElement.scrollIntoView?.({ block: 'nearest' });
      this.searchInput()?.nativeElement.focus({ preventScroll: true });
      this.revealActive();
    });
  }

  /** Un clic fuera del selector lo cierra. */
  protected onDocumentMouseDown(event: MouseEvent): void {
    const target = event.target as Node;
    if (
      this.open() &&
      !this.panel()?.nativeElement.contains(target) &&
      !this.trigger().nativeElement.contains(target)
    ) {
      this.open.set(false);
    }
  }

  /** Cierra solo el selector, no el modal. */
  protected onEscape(event: Event): void {
    if (this.open()) {
      event.stopPropagation();
      this.close();
    }
  }

  protected onSearch(value: string): void {
    this.search.set(value);
    this.activeId.set(this.selectableIds()[0] ?? null);
  }

  protected onKey(event: KeyboardEvent): void {
    const ids = this.selectableIds();
    const index = ids.indexOf(this.activeId() ?? -1);
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      const next = event.key === 'ArrowDown' ? index + 1 : index - 1;
      this.activeId.set(ids[Math.min(Math.max(next, 0), ids.length - 1)] ?? null);
      this.revealActive();
    } else if (event.key === 'Enter') {
      event.preventDefault();
      const id = this.activeId();
      if (id !== null && ids.includes(id)) {
        this.choose(id);
      }
    }
  }

  /** Que la opción marcada con el teclado quede a la vista. */
  private revealActive(): void {
    this.panel()
      ?.nativeElement.querySelector(`#income-account-${this.activeId()}`)
      ?.scrollIntoView?.({ block: 'nearest' });
  }

  protected choose(id: number): void {
    this.chosen.emit(id === NONE ? null : id);
    this.close();
  }

  private close(): void {
    this.open.set(false);
    this.trigger().nativeElement.focus();
  }
}
