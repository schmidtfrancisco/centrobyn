import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import {
  LucideArrowDown,
  LucideArrowUp,
  LucideCalendar,
  LucideChevronDown,
  LucideChevronLeft,
  LucideChevronRight,
  LucideDownload,
  LucideFileChartColumn,
  LucideFlagTriangleRight,
  LucideFunnelX,
  LucideLandmark,
  LucideLoaderCircle,
  LucideRotateCcw,
  LucideSearchX,
  LucideShieldX,
  LucideWallet,
} from '@lucide/angular';
import { problemCode } from '../../core/api/api-problem';
import { DateField } from '../../shared/date-field/date-field';
import { ExportAlert } from '../../shared/export/export-alert';
import { EXPORT_LABELS } from '../../shared/export/export-file';
import { ExportRunner } from '../../shared/export/export-runner';
import { FieldError } from '../../shared/field-error/field-error';
import { formatDate, toIso } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import {
  FinancialAccount,
  FinancialAccountsService,
} from '../financial-accounts/financial-accounts.service';
import {
  ACCOUNT_STATEMENT_PAGE_SIZES,
  AccountStatement,
  AccountStatementPageSize,
  AccountStatementService,
} from './account-statement.service';
import { AccountStatementExport, StatementExportChoice } from './account-statement-export';
import { FinancialAccountSelect } from './financial-account-select';
import { currentMonth, dateError, describePeriod, validDate } from './report-period';

/** Un botón de página o un salto (`…`) entre páginas lejanas. */
type PageLink = number | 'gap';

type OptionsStatus = 'loading' | 'ready' | 'error';

const COUNT = new Intl.NumberFormat('es-AR');

/** El día anterior a una fecha `AAAA-MM-DD`. */
function dayBefore(iso: string): string {
  const [year, month, day] = iso.split('-').map(Number);
  const date = new Date(Date.UTC(year, month - 1, day - 1));
  return toIso(date.getUTCFullYear(), date.getUTCMonth() + 1, date.getUTCDate());
}

/**
 * Resumen de una cuenta financiera (US-109): todo lo que entró y salió de una cuenta
 * en un período, con el saldo inicial, el final y el saldo después de cada línea,
 * para controlarla contra el extracto del banco o el conteo de la caja. Al entrar no
 * hay cuenta elegida. Los filtros se aplican apenas cambian y vuelven a la primera
 * página. Saldos y totales son los del período completo, no los de la página. Solo
 * consulta. «Exportar» (US-110) descarga el resumen completo de una o varias cuentas
 * en PDF o Excel.
 */
@Component({
  selector: 'app-account-statement',
  imports: [
    AccountStatementExport,
    DateField,
    ExportAlert,
    FieldError,
    FinancialAccountSelect,
    LucideArrowDown,
    LucideArrowUp,
    LucideCalendar,
    LucideChevronDown,
    LucideChevronLeft,
    LucideChevronRight,
    LucideDownload,
    LucideFileChartColumn,
    LucideFlagTriangleRight,
    LucideFunnelX,
    LucideLandmark,
    LucideLoaderCircle,
    LucideRotateCcw,
    LucideSearchX,
    LucideShieldX,
    LucideWallet,
  ],
  templateUrl: './account-statement.html',
  host: { class: 'flex flex-1 flex-col gap-6 short:gap-4' },
})
export class AccountStatementPage {
  private readonly api = inject(AccountStatementService);
  private readonly financialAccountsApi = inject(FinancialAccountsService);
  private readonly injector = inject(Injector);
  private readonly table = viewChild<ElementRef<HTMLElement>>('table');

  protected readonly formatMoney = formatMoney;
  protected readonly formatDate = formatDate;
  protected readonly formatCount = (value: number) => COUNT.format(value);
  protected readonly pageSizes = ACCOUNT_STATEMENT_PAGE_SIZES;

  // ---- Filtros -----------------------------------------------------------

  private readonly defaults = currentMonth();
  /** Lo escrito en cada campo, DD/MM/AAAA. */
  protected readonly fromText = signal(this.defaults.from);
  protected readonly toText = signal(this.defaults.to);
  protected readonly financialAccountId = signal<number | null>(null);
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
      this.financialAccountId() !== null,
  );

  // ---- Páginas -----------------------------------------------------------

  protected readonly page = signal(0);
  protected readonly size = signal<AccountStatementPageSize>(ACCOUNT_STATEMENT_PAGE_SIZES[0]);

  // ---- Cuentas para elegir -----------------------------------------------

  protected readonly financialAccounts = signal<FinancialAccount[]>([]);
  protected readonly financialAccountsStatus = signal<OptionsStatus>('loading');

  // ---- Resumen -----------------------------------------------------------

  /** `idle`: todavía no se eligió una cuenta. */
  protected readonly status = signal<'idle' | 'loading' | 'ready' | 'error' | 'forbidden'>('idle');
  /** Falló un pedido posterior al primero: se sigue viendo lo anterior. */
  protected readonly refreshFailed = signal(false);
  protected readonly report = signal<AccountStatement | null>(null);

  /** De cuándo es lo que se ve, aunque los filtros ya digan otra cosa. */
  protected readonly shownPeriod = computed(() => {
    const report = this.report();
    return report && describePeriod(report.from, report.to);
  });

  /** El saldo inicial es el del cierre del día anterior a la fecha desde. */
  protected readonly openingDate = computed(() => {
    const report = this.report();
    return report ? formatDate(dayBefore(report.from)) : '';
  });

  protected readonly pageCount = computed(() => {
    const report = this.report();
    return report ? Math.max(1, Math.ceil(report.total / report.size)) : 1;
  });

  /** En la primera página va el saldo inicial arriba; en la última, el final abajo. */
  protected readonly isFirstPage = computed(() => (this.report()?.page ?? 0) === 0);
  protected readonly isLastPage = computed(
    () => (this.report()?.page ?? 0) >= this.pageCount() - 1,
  );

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

  protected readonly exportLabels = EXPORT_LABELS;
  protected readonly exportOpen = signal(false);

  /**
   * El período que se exporta: el del resumen que se ve o, si todavía no se eligió
   * una cuenta, el de los filtros. `null` si las fechas no son válidas.
   */
  protected readonly exportPeriod = computed(() => {
    const report = this.report();
    if (report) {
      return { from: report.from, to: report.to };
    }
    const [from, to] = [this.from(), this.to()];
    return from !== null && to !== null && from <= to ? { from, to } : null;
  });
  protected readonly exportPeriodText = computed(() => {
    const period = this.exportPeriod();
    return period ? `${formatDate(period.from)} – ${formatDate(period.to)}` : '';
  });

  protected readonly exports = new ExportRunner((code) => {
    if (code === 'FORBIDDEN') {
      this.status.set('forbidden');
      return null;
    }
    if (code === 'FINANCIAL_ACCOUNT_NOT_FOUND') {
      void this.loadFinancialAccounts();
      return {
        message:
          'Una de las cuentas elegidas ya no existe. No se descargó nada; elegí las cuentas de nuevo.',
        retryable: false,
      };
    }
    return undefined;
  });

  /** Solo vale la respuesta del último pedido. */
  private lastRequest = 0;
  /** Se cambió de página o de tamaño: al llegar la página, se muestra desde su comienzo. */
  private scrollToTable = false;

  constructor() {
    void this.loadFinancialAccounts();
  }

  /**
   * Sin cuenta, o con una fecha que falta o no es válida, no se pide nada: queda lo
   * último que se pidió.
   */
  protected async load(): Promise<void> {
    const [financialAccountId, from, to] = [this.financialAccountId(), this.from(), this.to()];
    if (financialAccountId === null || from === null || to === null || from > to) {
      return;
    }
    const [page, size] = [this.page(), this.size()];
    const id = ++this.lastRequest;
    if (this.status() !== 'ready') {
      this.status.set('loading');
    }
    try {
      const report = await this.api.report({ financialAccountId, from, to, page, size });
      if (id !== this.lastRequest) {
        return;
      }
      // Si la página quedó después de la última (cambiaron los datos), se va a la última.
      if (report.items.length === 0 && report.total > 0 && page > 0) {
        this.page.set(Math.ceil(report.total / size) - 1);
        await this.load();
        return;
      }
      this.report.set(report);
      this.refreshFailed.set(false);
      this.status.set('ready');
      if (this.scrollToTable) {
        this.scrollToTable = false;
        afterNextRender(() => this.showTableStart(), { injector: this.injector });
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

  protected async loadFinancialAccounts(): Promise<void> {
    this.financialAccountsStatus.set('loading');
    try {
      this.financialAccounts.set(await this.financialAccountsApi.list());
      this.financialAccountsStatus.set('ready');
    } catch (error) {
      if (problemCode(error) === 'FORBIDDEN') {
        this.status.set('forbidden');
      }
      this.financialAccountsStatus.set('error');
    }
  }

  /** Exporta las cuentas elegidas en el modal, con el período de la pantalla. */
  protected onExport(choice: StatementExportChoice): void {
    const period = this.exportPeriod();
    this.exportOpen.set(false);
    if (!period) {
      return;
    }
    const request = { financialAccountIds: choice.financialAccountIds, ...period };
    void this.exports.run(choice.format, () => this.api.export(request, choice.format));
  }

  protected onAccount(id: number): void {
    this.financialAccountId.set(id);
    this.filtersChanged();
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

  /** Vuelve al mes en curso y sin cuenta elegida, como al entrar. */
  protected clearFilters(): void {
    this.fromText.set(this.defaults.from);
    this.toText.set(this.defaults.to);
    this.financialAccountId.set(null);
    this.page.set(0);
    this.lastRequest++;
    this.report.set(null);
    this.refreshFailed.set(false);
    this.status.set('idle');
  }

  protected goTo(page: number): void {
    const current = this.report()?.page ?? 0;
    if (page < 0 || page >= this.pageCount() || page === current) {
      return;
    }
    this.page.set(page);
    this.scrollToTable = true;
    void this.load();
  }

  protected onSize(value: string): void {
    this.size.set(Number(value) as AccountStatementPageSize);
    this.page.set(0);
    this.scrollToTable = true;
    void this.load();
  }

  /**
   * Los controles de página quedan al pie: si el comienzo de la tabla quedó arriba,
   * fuera de la vista, se sube hasta él para ver la página desde su primera línea.
   */
  private showTableStart(): void {
    const table = this.table()?.nativeElement;
    if (table && table.getBoundingClientRect().top < 0) {
      table.scrollIntoView?.({ block: 'start' });
    }
  }

  /** Lo elegido cambió: se pide de nuevo desde la primera página. */
  private filtersChanged(): void {
    this.page.set(0);
    void this.load();
  }
}
