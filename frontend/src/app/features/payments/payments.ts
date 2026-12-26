import { Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  LucideArrowLeftRight,
  LucideBan,
  LucideBanknote,
  LucideChevronDown,
  LucideChevronLeft,
  LucideChevronRight,
  LucideChevronUp,
  LucideCircleDollarSign,
  LucideCreditCard,
  LucideDynamicIcon,
  LucideFunnelX,
  LucideInfo,
  LucideReceipt,
  LucideSearch,
  LucideSlidersHorizontal,
  LucideRepeat,
  LucideX,
  type LucideIcon,
} from '@lucide/angular';
import { AuthService } from '../../core/auth/auth.service';
import { problemCode } from '../../core/api/api-problem';
import { DateField } from '../../shared/date-field/date-field';
import { ExportAlert } from '../../shared/export/export-alert';
import { ExportFormat } from '../../shared/export/export-file';
import { ExportMenu } from '../../shared/export/export-menu';
import { ExportRunner } from '../../shared/export/export-runner';
import { currentMonth, describePeriod, formatDate, parseDate } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { formatMemberNumber } from '../../shared/format/person';
import { MenuPlacement } from '../../shared/menu/menu-placement';
import { Modal } from '../../shared/modal/modal';
import { FinancialAccountsService } from '../financial-accounts/financial-accounts.service';
import { PaymentBadge } from './payment-badge';
import { PaymentFilterSelect } from './payment-filter-select';
import {
  ListedPayment,
  NamedPaymentReference,
  PaymentDetail,
  PaymentFilters,
  PaymentPage,
  PaymentQueryService,
} from './payment-query.service';
import { PaymentMethod, PaymentsService } from './payments.service';

const METHOD_ICONS = new Map<string, LucideIcon>([
  ['CASH', LucideBanknote],
  ['TRANSFER', LucideArrowLeftRight],
  ['DEBIT', LucideRepeat],
]);

function defaultFilters(): PaymentFilters {
  return {
    ...currentMonth(),
    search: '',
    paymentMethodIds: [],
    financialAccountIds: [],
    status: '',
  };
}

function queryDates({ from, to }: Pick<PaymentFilters, 'from' | 'to'>) {
  return { from: parseDate(from) ?? '', to: parseDate(to) ?? '' };
}

function queryFilters(filters: PaymentFilters): PaymentFilters {
  return { ...filters, ...queryDates(filters) };
}

@Component({
  selector: 'app-payments',
  imports: [
    DateField,
    RouterLink,
    ExportAlert,
    ExportMenu,
    Modal,
    MenuPlacement,
    PaymentBadge,
    PaymentFilterSelect,
    LucideBan,
    LucideBanknote,
    LucideChevronDown,
    LucideChevronLeft,
    LucideChevronRight,
    LucideChevronUp,
    LucideCircleDollarSign,
    LucideDynamicIcon,
    LucideFunnelX,
    LucideInfo,
    LucideReceipt,
    LucideSearch,
    LucideSlidersHorizontal,
    LucideX,
  ],
  templateUrl: './payments.html',
  host: {
    class: 'flex min-w-0 flex-1 flex-col gap-6 short:gap-4',
    '(document:mousedown)': 'closeRowMenuOutside($event)',
    '(document:keydown.escape)': 'rowMenu.set(null)',
  },
})
export class Payments {
  private readonly api = inject(PaymentQueryService);
  private readonly paymentMethods = inject(PaymentsService);
  private readonly financialAccounts = inject(FinancialAccountsService);
  private readonly auth = inject(AuthService);
  private searchTimer?: ReturnType<typeof setTimeout>;

  protected readonly receiptIcon = LucideReceipt;
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatMemberNumber = formatMemberNumber;
  protected readonly statusOptions: { id: PaymentFilters['status']; name: string }[] = [
    { id: '', name: 'Todos' },
    { id: 'ACTIVE', name: 'Vigentes' },
    { id: 'CANCELLED', name: 'Anulados' },
  ];
  protected readonly pageSizes = [25, 50, 100].map((id) => ({ id, name: String(id) }));

  protected readonly canRead = computed(() =>
    this.auth
      .user()
      ?.roles.some((role) => role === 'ADMIN' || role === 'STAFF' || role === 'ACCOUNTANT'),
  );
  protected readonly canWrite = computed(() =>
    this.auth.user()?.roles.some((role) => role === 'ADMIN' || role === 'STAFF'),
  );
  protected readonly filters = signal(defaultFilters());
  protected readonly applied = signal(this.filters());
  protected readonly periodLabel = computed(() => {
    const { from, to } = queryDates(this.applied());
    if (from && to) return describePeriod(from, to);
    if (from) return `Desde ${formatDate(from)}`;
    if (to) return `Hasta ${formatDate(to)}`;

    const month = queryDates(currentMonth());
    return describePeriod(month.from, month.to);
  });
  protected readonly page = signal(0);
  protected readonly size = signal(25);
  protected readonly reload = signal(0);
  protected readonly result = signal<PaymentPage | null>(null);
  protected readonly loading = signal(true);
  protected readonly listError = signal('');
  protected readonly methods = signal<PaymentMethod[]>([]);
  protected readonly accounts = signal<NamedPaymentReference[]>([]);
  protected readonly optionsError = signal(false);
  protected readonly moreFilters = signal(false);
  protected readonly rowMenu = signal<number | null>(null);
  protected readonly selected = signal<ListedPayment | null>(null);
  protected readonly receiptView = signal(false);
  protected readonly detail = signal<PaymentDetail | null>(null);
  protected readonly detailError = signal('');
  protected readonly exporting = new ExportRunner((code) =>
    code === 'NOTHING_TO_EXPORT'
      ? { message: 'No hay cobros para exportar con esos filtros.', retryable: false }
      : undefined,
  );
  private readonly fromDate = computed(() => parseDate(this.filters().from));
  private readonly toDate = computed(() => parseDate(this.filters().to));
  protected readonly invalidFrom = computed(() => this.fromDate() === 'invalid');
  protected readonly invalidTo = computed(() => this.toDate() === 'invalid');
  protected readonly invalidRange = computed(() => {
    const from = this.fromDate();
    const to = this.toDate();
    return !!from && !!to && from !== 'invalid' && to !== 'invalid' && from > to;
  });
  protected readonly filterCount = computed(() => {
    const filters = this.filters();
    return (
      Number(!!filters.paymentMethodIds.length) +
      Number(!!filters.financialAccountIds.length) +
      Number(!!filters.status)
    );
  });
  protected readonly canExport = computed(
    () => !this.loading() && !!this.result()?.total && this.applied() === this.filters(),
  );
  protected readonly chargesByMember = computed(() => {
    const grouped = new Map<number, PaymentDetail['charges']>();
    for (const charge of this.detail()?.charges ?? []) {
      const id = charge.member.id;
      const charges = grouped.get(id);
      if (charges) {
        charges.push(charge);
      } else {
        grouped.set(id, [charge]);
      }
    }
    return grouped;
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.searchTimer));
    if (this.canRead()) {
      this.loadOptions();
    }
    effect((onCleanup) => {
      if (!this.canRead()) return;
      const filters = this.applied();
      const page = this.page();
      const size = this.size();
      this.reload();
      this.loading.set(true);
      this.listError.set('');
      this.rowMenu.set(null);
      let current = true;
      onCleanup(() => {
        current = false;
      });
      void this.api
        .list(queryFilters(filters), page, size)
        .then((result) => {
          if (!current) return;
          if (page > 0 && !result.items.length) {
            this.page.set(Math.max(0, Math.ceil(result.total / size) - 1));
          } else {
            this.result.set(result);
          }
        })
        .catch((error: unknown) => {
          if (current) {
            this.result.set(null);
            this.listError.set(
              problemCode(error) === 'FORBIDDEN'
                ? 'No tenés permiso para consultar los cobros.'
                : 'No pudimos cargar los cobros.',
            );
          }
        })
        .finally(() => {
          if (current) this.loading.set(false);
        });
    });
    effect((onCleanup) => {
      const item = this.selected();
      this.detail.set(null);
      this.detailError.set('');
      if (!item) return;
      let current = true;
      onCleanup(() => {
        current = false;
      });
      void this.api
        .detail(item.id)
        .then((detail) => {
          if (current) this.detail.set(detail);
        })
        .catch((error: unknown) => {
          if (current) {
            this.detailError.set(
              problemCode(error) === 'PAYMENT_NOT_FOUND'
                ? 'No se encontró el cobro.'
                : 'No pudimos cargar el detalle del cobro.',
            );
          }
        });
    });
  }

  protected loadOptions(): void {
    this.optionsError.set(false);
    void this.paymentMethods
      .methods()
      .then((methods) => this.methods.set(methods))
      .catch(() => this.optionsError.set(true));
    void this.financialAccounts
      .list()
      .then((accounts) => this.accounts.set(accounts))
      .catch(() => this.optionsError.set(true));
  }

  protected changeFilter<K extends keyof PaymentFilters>(key: K, value: PaymentFilters[K]): void {
    this.filters.update((filters) => ({ ...filters, [key]: value }));
    clearTimeout(this.searchTimer);
    if (key === 'search') {
      this.searchTimer = setTimeout(() => this.applyFilters(), 250);
    } else {
      this.applyFilters();
    }
  }

  protected applyFilters(): void {
    clearTimeout(this.searchTimer);
    if (
      this.invalidFrom() ||
      this.invalidTo() ||
      this.invalidRange() ||
      this.applied() === this.filters()
    )
      return;
    this.page.set(0);
    this.applied.set(this.filters());
  }

  protected resetFilters(): void {
    this.filters.set(defaultFilters());
    this.applyFilters();
  }

  protected changeSize(value: number): void {
    this.size.set(value);
    this.page.set(0);
  }

  protected open(item: ListedPayment, receipt = false): void {
    this.rowMenu.set(null);
    this.receiptView.set(receipt);
    this.selected.set(item);
  }

  protected closeRowMenuOutside(event: MouseEvent): void {
    const target = event.target;
    if (target instanceof Element && !target.closest('[data-payment-row-actions]')) {
      this.rowMenu.set(null);
    }
  }

  protected methodIcon(id: number) {
    const code = this.methods().find((method) => method.id === id)?.code;
    return METHOD_ICONS.get(code ?? '') ?? LucideCreditCard;
  }

  protected export(format: ExportFormat): void {
    if (!this.canExport()) return;
    const filters = queryFilters(this.applied());
    void this.exporting.run(format, () => this.api.export(filters, format));
  }
}
