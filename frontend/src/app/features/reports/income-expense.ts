import { Component, computed, inject, signal } from '@angular/core';
import {
  LucideArrowDown,
  LucideArrowUp,
  LucideCalendar,
  LucideFileChartColumn,
  LucideFunnelX,
  LucideListTree,
  LucidePower,
  LucideRotateCcw,
  LucideSearchX,
  LucideShieldX,
  LucideTrendingDown,
  LucideTrendingUp,
} from '@lucide/angular';
import { problemCode } from '../../core/api/api-problem';
import { DateField } from '../../shared/date-field/date-field';
import { ExportAlert } from '../../shared/export/export-alert';
import { ExportFormat } from '../../shared/export/export-file';
import { ExportMenu } from '../../shared/export/export-menu';
import { ExportRunner } from '../../shared/export/export-runner';
import { FieldError } from '../../shared/field-error/field-error';
import { formatDate } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { Account, AccountType, AccountsService } from '../accounts/accounts.service';
import { AccountFilter } from './account-filter';
import { currentMonth, dateError, describePeriod, validDate } from './report-period';
import { AccountAmount, IncomeExpenseReport, IncomeExpenseService } from './income-expense.service';

const COUNT = new Intl.NumberFormat('es-AR');

/** El reporte que se está viendo, con las cuentas que se habían elegido al pedirlo. */
interface Shown {
  report: IncomeExpenseReport;
  accountIds: readonly number[];
}

interface Block {
  title: string;
  totalLabel: string;
  emptyMessage: string;
  items: AccountAmount[];
  total: number;
}

/**
 * Ingresos y egresos por cuenta (US-107): cuánto entró y cuánto salió en cada
 * cuenta del plan durante un período, por lo percibido. Los filtros se aplican
 * apenas cambian. Solo consulta: no hay acciones sobre las filas. «Exportar»
 * (US-110) descarga lo que se ve en PDF o Excel.
 */
@Component({
  selector: 'app-income-expense',
  imports: [
    AccountFilter,
    DateField,
    ExportAlert,
    ExportMenu,
    FieldError,
    LucideArrowDown,
    LucideArrowUp,
    LucideCalendar,
    LucideFileChartColumn,
    LucideFunnelX,
    LucideListTree,
    LucidePower,
    LucideRotateCcw,
    LucideSearchX,
    LucideShieldX,
    LucideTrendingDown,
    LucideTrendingUp,
  ],
  templateUrl: './income-expense.html',
  host: { class: 'flex flex-1 flex-col gap-6 short:gap-4' },
})
export class IncomeExpense {
  private readonly api = inject(IncomeExpenseService);
  private readonly accountsApi = inject(AccountsService);

  protected readonly formatMoney = formatMoney;

  // ---- Filtros -----------------------------------------------------------

  private readonly defaults = currentMonth();
  /** Lo escrito en cada campo, DD/MM/AAAA. */
  protected readonly fromText = signal(this.defaults.from);
  protected readonly toText = signal(this.defaults.to);
  protected readonly accountIds = signal<readonly number[]>([]);
  /** Si ya se salió del campo: recién ahí se marca una fecha a medio escribir. */
  protected readonly fromLeft = signal(false);
  protected readonly toLeft = signal(false);

  /** La fecha de cada campo; `null` si falta o no es válida. Es el límite del otro calendario. */
  protected readonly from = computed(() => validDate(this.fromText()));
  protected readonly to = computed(() => validDate(this.toText()));

  private readonly inverted = computed(() => {
    const [from, to] = [this.from(), this.to()];
    return from !== null && to !== null && from > to;
  });
  protected readonly fromError = computed(() => dateError(this.fromText(), this.fromLeft()));
  protected readonly toError = computed(
    () =>
      dateError(this.toText(), this.toLeft()) ??
      (this.inverted() ? 'No puede ser anterior a la fecha desde.' : null),
  );

  protected readonly hasFilters = computed(
    () =>
      this.fromText() !== this.defaults.from ||
      this.toText() !== this.defaults.to ||
      this.accountIds().length > 0,
  );

  // ---- Plan de cuentas ---------------------------------------------------

  protected readonly accounts = signal<Account[]>([]);
  protected readonly accountsStatus = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly accountsSummary = computed(() => this.describe(this.accountIds()));

  // ---- Reporte -----------------------------------------------------------

  protected readonly status = signal<'loading' | 'ready' | 'error' | 'forbidden'>('loading');
  /** Falló un pedido posterior al primero: se sigue viendo lo anterior. */
  protected readonly refreshFailed = signal(false);
  private readonly shown = signal<Shown | null>(null);
  protected readonly report = computed(() => this.shown()?.report ?? null);

  /** De cuándo y de qué cuentas es lo que se ve, aunque los filtros ya digan otra cosa. */
  protected readonly shownPeriod = computed(() => {
    const report = this.report();
    return report && describePeriod(report.from, report.to);
  });
  protected readonly shownAccounts = computed(() => this.describe(this.shown()?.accountIds ?? []));

  /** Recursos y gastos; vacío si no hubo ningún movimiento. */
  protected readonly blocks = computed<Block[]>(() => {
    const shown = this.shown();
    if (!shown || (shown.report.income.length === 0 && shown.report.expenses.length === 0)) {
      return [];
    }
    const { report, accountIds } = shown;
    const blocks: Block[] = [];
    if (report.income.length > 0 || this.includes(accountIds, 'INCOME')) {
      blocks.push({
        title: 'Recursos',
        totalLabel: 'Total recursos',
        emptyMessage: 'No hay recursos en este período.',
        items: report.income,
        total: report.totalIncome,
      });
    }
    if (report.expenses.length > 0 || this.includes(accountIds, 'EXPENSE')) {
      blocks.push({
        title: 'Gastos',
        totalLabel: 'Total gastos',
        emptyMessage: 'No hay gastos en este período.',
        items: report.expenses,
        total: report.totalExpenses,
      });
    }
    return blocks;
  });

  // ---- Exportar ----------------------------------------------------------

  /** Cuántas cuentas y de qué período se exportan: lo que se ve. */
  protected readonly exportSummary = computed(() => {
    const report = this.report();
    if (!report) {
      return null;
    }
    const count = report.income.length + report.expenses.length;
    return {
      count: COUNT.format(count),
      period: `${formatDate(report.from)} – ${formatDate(report.to)}`,
      before: count === 1 ? 'Exporta la' : 'Exporta las',
      after: count === 1 ? 'cuenta del período' : 'cuentas del período',
    };
  });

  protected readonly exports = new ExportRunner((code) => {
    if (code === 'FORBIDDEN') {
      this.status.set('forbidden');
      return null;
    }
    if (code === 'NOTHING_TO_EXPORT') {
      // Los movimientos cambiaron desde que se cargó el reporte.
      void this.load();
      return { message: 'No hay movimientos para exportar en este período.', retryable: false };
    }
    return undefined;
  });

  /** Solo vale la respuesta del último pedido. */
  private lastRequest = 0;

  constructor() {
    void this.load();
    void this.loadAccounts();
  }

  /** Con una fecha que falta o no es válida no se pide nada: queda lo último que se pidió. */
  protected async load(): Promise<void> {
    const [from, to, accountIds] = [this.from(), this.to(), this.accountIds()];
    if (from === null || to === null || from > to) {
      return;
    }
    const id = ++this.lastRequest;
    if (this.status() === 'error') {
      this.status.set('loading');
    }
    try {
      const report = await this.api.report({ from, to, accountIds });
      if (id === this.lastRequest) {
        this.shown.set({ report, accountIds });
        this.refreshFailed.set(false);
        this.status.set('ready');
      }
    } catch (error) {
      if (id !== this.lastRequest) {
        return;
      }
      if (problemCode(error) === 'FORBIDDEN') {
        this.status.set('forbidden');
      } else if (this.status() === 'ready') {
        this.refreshFailed.set(true);
      } else {
        this.status.set('error');
      }
    }
  }

  /** Exporta lo que se ve, con el período y las cuentas con que se pidió. */
  protected onExport(format: ExportFormat): void {
    const shown = this.shown();
    if (!shown) {
      return;
    }
    const query = { from: shown.report.from, to: shown.report.to, accountIds: shown.accountIds };
    void this.exports.run(format, () => this.api.export(query, format));
  }

  protected async loadAccounts(): Promise<void> {
    this.accountsStatus.set('loading');
    try {
      this.accounts.set(await this.accountsApi.list());
      this.accountsStatus.set('ready');
    } catch {
      this.accountsStatus.set('error');
    }
  }

  protected onFrom(text: string): void {
    this.fromText.set(text);
    this.fromLeft.set(false);
    void this.load();
  }

  protected onTo(text: string): void {
    this.toText.set(text);
    this.toLeft.set(false);
    void this.load();
  }

  protected toggleAccount(id: number): void {
    const ids = this.accountIds();
    this.setAccounts(ids.includes(id) ? ids.filter((other) => other !== id) : [...ids, id]);
  }

  protected setAccounts(ids: readonly number[]): void {
    this.accountIds.set(ids);
    void this.load();
  }

  protected clearFilters(): void {
    this.fromText.set(this.defaults.from);
    this.toText.set(this.defaults.to);
    this.setAccounts([]);
  }

  /** `Todas las cuentas`, el nombre si es una sola, o cuántas son. */
  private describe(ids: readonly number[]): string {
    if (ids.length === 0) {
      return 'Todas las cuentas';
    }
    return ids.length === 1
      ? (this.accounts().find((account) => account.id === ids[0])?.name ?? '1 cuenta')
      : `${ids.length} cuentas`;
  }

  /** Si entre las elegidas hay alguna de ese tipo; sin ninguna elegida, son todas. */
  private includes(ids: readonly number[], type: AccountType): boolean {
    return (
      ids.length === 0 ||
      this.accounts().some((account) => account.accountType === type && ids.includes(account.id))
    );
  }
}
