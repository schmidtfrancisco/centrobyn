import { Component, computed, input, linkedSignal, output, signal } from '@angular/core';
import {
  LucideCheck,
  LucideDownload,
  LucideDynamicIcon,
  LucideFileSpreadsheet,
  LucideFileText,
  LucideLock,
  LucidePower,
  LucideX,
} from '@lucide/angular';
import { ExportFormat } from '../../shared/export/export-file';
import { Modal } from '../../shared/modal/modal';
import {
  FINANCIAL_ACCOUNT_TYPES,
  FinancialAccount,
} from '../financial-accounts/financial-accounts.service';

/** Lo elegido en el modal: las cuentas, en el orden del selector, y el formato. */
export interface StatementExportChoice {
  financialAccountIds: number[];
  format: ExportFormat;
}

const FORMATS: { value: ExportFormat; label: string; hint: string }[] = [
  { value: 'pdf', label: 'PDF', hint: 'Para imprimir o compartir' },
  { value: 'xlsx', label: 'Excel', hint: 'Para trabajar los datos (.xlsx)' },
];

/**
 * «Exportar resumen de cuentas» (US-110): elegir una o varias cuentas financieras,
 * activas o inactivas, y el formato. El período es el de la pantalla y acá no se
 * cambia. Viene elegida la cuenta que se está viendo; sin ninguna, no se puede exportar.
 */
@Component({
  selector: 'app-account-statement-export',
  imports: [
    LucideCheck,
    LucideDownload,
    LucideDynamicIcon,
    LucideFileSpreadsheet,
    LucideFileText,
    LucideLock,
    LucidePower,
    LucideX,
    Modal,
  ],
  template: `
    <app-modal
      title="Exportar resumen de cuentas"
      [icon]="downloadIcon"
      [iconSize]="16"
      size="wide"
      (closed)="closed.emit()"
    >
      <div class="flex flex-none items-center gap-3 rounded-lg border bg-neutral-50 px-4 py-2.5">
        <svg lucideLock [size]="16" aria-hidden="true" class="flex-none text-neutral-500"></svg>
        <div class="flex flex-col gap-0.5">
          <span data-testid="export-period" class="text-sm font-semibold tabular-nums">{{
            'Período: ' + period()
          }}</span>
          <span class="help-text">Es el de la pantalla; se cambia desde los filtros.</span>
        </div>
      </div>

      <div class="flex flex-none flex-col gap-2">
        <div class="flex items-center justify-between">
          <span id="export-accounts-label" class="subsection-title">Cuentas</span>
          <button
            type="button"
            class="cursor-pointer text-sm font-semibold underline underline-offset-2 hover:text-neutral-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
            (click)="toggleAll()"
          >
            {{ allChosen() ? 'Quitar todas' : 'Elegir todas' }}
          </button>
        </div>
        <div
          role="group"
          aria-labelledby="export-accounts-label"
          class="flex flex-col overflow-hidden rounded-lg border bg-white"
        >
          @for (account of sorted(); track account.id; let last = $last) {
            @let type = types[account.accountType];
            @let checked = chosen().includes(account.id);
            <button
              type="button"
              role="checkbox"
              [attr.aria-checked]="checked"
              class="flex h-10 w-full flex-none cursor-pointer items-center gap-3 px-3 text-left text-sm hover:bg-neutral-100 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900"
              [class.border-b]="!last"
              [class.border-neutral-100]="!last"
              (click)="toggle(account.id)"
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
              <span class="min-w-0 truncate" [title]="account.name">{{ account.name }}</span>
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
        </div>
      </div>

      <div class="flex flex-none flex-col gap-2">
        <span id="export-format-label" class="subsection-title">Formato</span>
        <div role="radiogroup" aria-labelledby="export-format-label" class="flex gap-3">
          @for (option of formats; track option.value) {
            @let selected = format() === option.value;
            <button
              type="button"
              role="radio"
              [attr.aria-checked]="selected"
              class="flex min-w-0 flex-1 cursor-pointer items-center gap-3 rounded-lg border bg-white px-4 py-3 text-left hover:border-neutral-900 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
              [class.border-neutral-900]="selected"
              (click)="format.set(option.value)"
            >
              <span
                class="flex size-4 flex-none items-center justify-center rounded-full border bg-white"
                [class]="selected ? 'border-neutral-900' : 'border-neutral-300'"
              >
                @if (selected) {
                  <span class="size-2 rounded-full bg-neutral-900"></span>
                }
              </span>
              @if (option.value === 'pdf') {
                <svg lucideFileText [size]="16" aria-hidden="true" class="flex-none"></svg>
              } @else {
                <svg lucideFileSpreadsheet [size]="16" aria-hidden="true" class="flex-none"></svg>
              }
              <span class="flex flex-col gap-0.5">
                <span class="text-sm font-semibold">{{ option.label }}</span>
                <span class="help-text">{{ option.hint }}</span>
              </span>
            </button>
          }
        </div>
        <p class="help-text text-pretty">
          Se arma un resumen por cuenta, cada uno con su saldo inicial y final.
        </p>
      </div>

      <ng-container modal-footer>
        <button
          type="button"
          class="flex h-10 cursor-pointer items-center gap-2 rounded-md border bg-white px-4 text-sm font-semibold whitespace-nowrap hover:border-neutral-300 hover:bg-neutral-100"
          (click)="closed.emit()"
        >
          <svg lucideX [size]="16" aria-hidden="true"></svg>
          Cancelar
        </button>
        <button
          type="button"
          class="flex h-10 items-center gap-2 rounded-md border border-neutral-900 bg-neutral-900 px-4 text-sm font-semibold whitespace-nowrap text-white enabled:cursor-pointer enabled:hover:border-neutral-700 enabled:hover:bg-neutral-700 disabled:cursor-not-allowed disabled:opacity-50"
          [disabled]="chosen().length === 0"
          (click)="confirm()"
        >
          <svg lucideDownload [size]="16" aria-hidden="true"></svg>
          Exportar
        </button>
      </ng-container>
    </app-modal>
  `,
})
export class AccountStatementExport {
  protected readonly types = FINANCIAL_ACCOUNT_TYPES;
  protected readonly formats = FORMATS;
  protected readonly downloadIcon = LucideDownload;

  /** Todas las cuentas financieras, activas e inactivas. */
  readonly accounts = input.required<FinancialAccount[]>();
  /** La cuenta que se está viendo; viene elegida. */
  readonly current = input<number | null>(null);
  /** «01/07/2026 – 31/07/2026». */
  readonly period = input.required<string>();

  readonly confirmed = output<StatementExportChoice>();
  readonly closed = output<void>();

  /** En el mismo orden que el selector de la pantalla: por nombre. */
  protected readonly sorted = computed(() =>
    [...this.accounts()].sort((a, b) => a.name.localeCompare(b.name, 'es')),
  );
  protected readonly chosen = linkedSignal<readonly number[]>(() => {
    const current = this.current();
    return current === null ? [] : [current];
  });
  protected readonly format = signal<ExportFormat>('pdf');
  protected readonly allChosen = computed(
    () => this.accounts().length > 0 && this.chosen().length === this.accounts().length,
  );

  protected toggle(id: number): void {
    const chosen = this.chosen();
    this.chosen.set(chosen.includes(id) ? chosen.filter((other) => other !== id) : [...chosen, id]);
  }

  protected toggleAll(): void {
    this.chosen.set(this.allChosen() ? [] : this.accounts().map((account) => account.id));
  }

  /** Las cuentas van en el orden en que aparecen en la lista, no en el que se tildaron. */
  protected confirm(): void {
    const chosen = this.chosen();
    if (chosen.length === 0) {
      return;
    }
    this.confirmed.emit({
      financialAccountIds: this.sorted()
        .filter((account) => chosen.includes(account.id))
        .map((account) => account.id),
      format: this.format(),
    });
  }
}
