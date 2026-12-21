import { Component, computed, inject, signal } from '@angular/core';
import {
  LucideArrowUp,
  LucideCalendar,
  LucideChevronDown,
  LucideChevronLeft,
  LucideChevronRight,
  LucideFileChartColumn,
  LucideFunnelX,
  LucideLandmark,
  LucideListTree,
  LucideRotateCcw,
  LucideSearchX,
  LucideShieldX,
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
import {
  FinancialAccount,
  FinancialAccountsService,
} from '../financial-accounts/financial-accounts.service';
import { AccountFilter } from './account-filter';
import { FinancialAccountFilter } from './financial-account-filter';
import {
  INCOME_DETAIL_PAGE_SIZES,
  IncomeDetailPageSize,
  IncomeDetailReport,
  IncomeDetailService,
} from './income-detail.service';
import { currentMonth, dateError, describePeriod, validDate } from './report-period';

/** El reporte que se está viendo, con las cuentas que se habían elegido al pedirlo. */
interface Shown {
  report: IncomeDetailReport;
  accountIds: readonly number[];
  financialAccountIds: readonly number[];
}

/** Un botón de página o un salto (`…`) entre páginas lejanas. */
type PageLink = number | 'gap';

type OptionsStatus = 'loading' | 'ready' | 'error';

const INCOME: readonly AccountType[] = ['INCOME'];
const COUNT = new Intl.NumberFormat('es-AR');

/**
 * Ingresos detallados (US-108): todo lo que entró en un período, línea por línea,
 * con la cuenta del plan y la cuenta financiera, por lo percibido. Los filtros se
 * aplican apenas cambian y vuelven a la primera página. El total es el de todas
 * las líneas que cumplen lo elegido, no el de la página. Solo consulta. «Exportar»
 * (US-110) descarga todas las líneas, no solo las de la página, en PDF o Excel.
 */
@Component({
  selector: 'app-income-detail',
  imports: [
    AccountFilter,
    DateField,
    ExportAlert,
    ExportMenu,
    FieldError,
    FinancialAccountFilter,
    LucideArrowUp,
    LucideCalendar,
    LucideChevronDown,
    LucideChevronLeft,
    LucideChevronRight,
    LucideFileChartColumn,
    LucideFunnelX,
    LucideLandmark,
    LucideListTree,
    LucideRotateCcw,
    LucideSearchX,
    LucideShieldX,
  ],
  templateUrl: './income-detail.html',
  host: { class: 'flex flex-1 flex-col gap-6 short:gap-4' },
})
export class IncomeDetail {
  private readonly api = inject(IncomeDetailService);
  private readonly accountsApi = inject(AccountsService);
  private readonly financialAccountsApi = inject(FinancialAccountsService);

  protected readonly formatMoney = formatMoney;
  protected readonly formatDate = formatDate;
  protected readonly formatCount = (value: number) => COUNT.format(value);
  protected readonly incomeTypes = INCOME;
  protected readonly pageSizes = INCOME_DETAIL_PAGE_SIZES;

  // ---- Filtros -----------------------------------------------------------

  private readonly defaults = currentMonth();
  /** Lo escrito en cada campo, DD/MM/AAAA. */
  protected readonly fromText = signal(this.defaults.from);
  protected readonly toText = signal(this.defaults.to);
  protected readonly accountIds = signal<readonly number[]>([]);
  protected readonly financialAccountIds = signal<readonly number[]>([]);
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
      this.accountIds().length > 0 ||
      this.financialAccountIds().length > 0,
  );

  // ---- Páginas -----------------------------------------------------------

  protected readonly page = signal(0);
  protected readonly size = signal<IncomeDetailPageSize>(INCOME_DETAIL_PAGE_SIZES[0]);

  // ---- Opciones de los filtros -------------------------------------------

  protected readonly accounts = signal<Account[]>([]);
  protected readonly accountsStatus = signal<OptionsStatus>('loading');
  protected readonly accountsSummary = computed(() => countSummary(this.accountIds()));

  protected readonly financialAccounts = signal<FinancialAccount[]>([]);
  protected readonly financialAccountsStatus = signal<OptionsStatus>('loading');
  protected readonly financialAccountsSummary = computed(() =>
    countSummary(this.financialAccountIds()),
  );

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
  protected readonly shownAccounts = computed(() =>
    describe(this.shown()?.accountIds ?? [], this.accounts(), 'cuentas'),
  );
  protected readonly shownFinancialAccounts = computed(() =>
    describe(
      this.shown()?.financialAccountIds ?? [],
      this.financialAccounts(),
      'cuentas financieras',
    ),
  );

  protected readonly pageCount = computed(() => {
    const report = this.report();
    return report ? Math.max(1, Math.ceil(report.total / report.size)) : 1;
  });

  /** «Mostrando 26–50 de 63». */
  protected readonly range = computed(() => {
    const report = this.report();
    if (!report || report.total === 0) {
      return { from: 0, to: 0 };
    }
    const start = report.page * report.size;
    return { from: start + 1, to: start + report.items.length };
  });

  /** La primera, la última y las vecinas de la actual; el resto se resume en `…`. */
  protected readonly pageLinks = computed<PageLink[]>(() => {
    const count = this.pageCount();
    const current = this.report()?.page ?? 0;
    const links: PageLink[] = [];
    for (let i = 0; i < count; i++) {
      if (i === 0 || i === count - 1 || Math.abs(i - current) <= 1) {
        links.push(i);
      } else if (links[links.length - 1] !== 'gap') {
        links.push('gap');
      }
    }
    return links;
  });

  // ---- Exportar ----------------------------------------------------------

  /** Cuántas líneas y de qué período se exportan: todas las de lo que se ve. */
  protected readonly exportSummary = computed(() => {
    const report = this.report();
    if (!report) {
      return null;
    }
    return {
      count: COUNT.format(report.total),
      period: `${formatDate(report.from)} – ${formatDate(report.to)}`,
      before: report.total === 1 ? 'Exporta la' : 'Exporta las',
      after: report.total === 1 ? 'línea del período' : 'líneas del período',
    };
  });

  protected readonly exports = new ExportRunner((code) => {
    if (code === 'FORBIDDEN') {
      this.status.set('forbidden');
      return null;
    }
    if (code === 'NOTHING_TO_EXPORT') {
      // Las líneas cambiaron desde que se cargó el reporte.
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
    void this.loadFinancialAccounts();
  }

  /** Con una fecha que falta o no es válida no se pide nada: queda lo último que se pidió. */
  protected async load(): Promise<void> {
    const [from, to] = [this.from(), this.to()];
    if (from === null || to === null || from > to) {
      return;
    }
    const [accountIds, financialAccountIds] = [this.accountIds(), this.financialAccountIds()];
    const [page, size] = [this.page(), this.size()];
    const id = ++this.lastRequest;
    if (this.status() === 'error') {
      this.status.set('loading');
    }
    try {
      const report = await this.api.report({
        from,
        to,
        accountIds,
        financialAccountIds,
        page,
        size,
      });
      if (id !== this.lastRequest) {
        return;
      }
      // Si la página quedó después de la última (cambiaron los datos), se va a la última.
      if (report.items.length === 0 && report.total > 0 && page > 0) {
        this.page.set(Math.ceil(report.total / size) - 1);
        await this.load();
        return;
      }
      this.shown.set({ report, accountIds, financialAccountIds });
      this.refreshFailed.set(false);
      this.status.set('ready');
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

  /** Exporta todas las líneas de lo que se ve, con el período y las cuentas con que se pidió. */
  protected onExport(format: ExportFormat): void {
    const shown = this.shown();
    if (!shown) {
      return;
    }
    const filter = {
      from: shown.report.from,
      to: shown.report.to,
      accountIds: shown.accountIds,
      financialAccountIds: shown.financialAccountIds,
    };
    void this.exports.run(format, () => this.api.export(filter, format));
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

  protected async loadFinancialAccounts(): Promise<void> {
    this.financialAccountsStatus.set('loading');
    try {
      this.financialAccounts.set(await this.financialAccountsApi.list());
      this.financialAccountsStatus.set('ready');
    } catch {
      this.financialAccountsStatus.set('error');
    }
  }

  protected onFrom(text: string): void {
    this.fromText.set(text);
    this.fromLeft.set(false);
    this.filtersChanged();
  }

  protected onTo(text: string): void {
    this.toText.set(text);
    this.toLeft.set(false);
    this.filtersChanged();
  }

  protected toggleAccount(id: number): void {
    this.accountIds.set(toggled(this.accountIds(), id));
    this.filtersChanged();
  }

  protected clearAccounts(): void {
    this.accountIds.set([]);
    this.filtersChanged();
  }

  protected toggleFinancialAccount(id: number): void {
    this.financialAccountIds.set(toggled(this.financialAccountIds(), id));
    this.filtersChanged();
  }

  protected clearFinancialAccounts(): void {
    this.financialAccountIds.set([]);
    this.filtersChanged();
  }

  protected clearFilters(): void {
    this.fromText.set(this.defaults.from);
    this.toText.set(this.defaults.to);
    this.accountIds.set([]);
    this.financialAccountIds.set([]);
    this.filtersChanged();
  }

  protected goTo(page: number): void {
    const current = this.report()?.page ?? 0;
    if (page < 0 || page >= this.pageCount() || page === current) {
      return;
    }
    this.page.set(page);
    void this.load();
  }

  protected onSize(value: string): void {
    this.size.set(Number(value) as IncomeDetailPageSize);
    this.page.set(0);
    void this.load();
  }

  /** Lo elegido cambió: se cuenta de nuevo desde la primera página. */
  private filtersChanged(): void {
    this.page.set(0);
    void this.load();
  }
}

function toggled(ids: readonly number[], id: number): readonly number[] {
  return ids.includes(id) ? ids.filter((other) => other !== id) : [...ids, id];
}

/** Lo que dice un selector: `Todas las cuentas` o cuántas se eligieron. */
function countSummary(ids: readonly number[]): string {
  if (ids.length === 0) {
    return 'Todas las cuentas';
  }
  return ids.length === 1 ? '1 cuenta' : `${ids.length} cuentas`;
}

/** Para el encabezado: `Todas las cuentas`, el nombre si es una sola, o `3 cuentas`. */
function describe(
  ids: readonly number[],
  options: readonly { id: number; name: string }[],
  plural: string,
): string {
  if (ids.length === 0) {
    return `Todas las ${plural}`;
  }
  return ids.length === 1
    ? (options.find((option) => option.id === ids[0])?.name ?? countSummary(ids))
    : `${ids.length} ${plural}`;
}
