import { Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  LucideEllipsis,
  LucidePlus,
  LucideReceipt,
  LucideSearch,
  LucideSlidersHorizontal,
  LucideWallet,
} from '@lucide/angular';
import { AuthService } from '../../core/auth/auth.service';
import { problemCode } from '../../core/api/api-problem';
import { ExportAlert } from '../../shared/export/export-alert';
import { ExportFormat } from '../../shared/export/export-file';
import { ExportMenu } from '../../shared/export/export-menu';
import { ExportRunner } from '../../shared/export/export-runner';
import { formatDate, todayIso, toIso } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { formatMemberNumber } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import { FinancialAccountsService } from '../financial-accounts/financial-accounts.service';
import { PaymentFilterSelect } from './payment-filter-select';
import {
  ListedPayment,
  NamedPaymentReference,
  PaymentDetail,
  PaymentFilters,
  PaymentPage,
  PaymentQueryService,
} from './payment-query.service';
import { PaymentsService } from './payments.service';

function defaultFilters(): PaymentFilters {
  const [year, month] = todayIso().split('-').map(Number);
  const last = new Date(Date.UTC(year, month, 0)).getUTCDate();
  return {
    from: toIso(year, month, 1),
    to: toIso(year, month, last),
    search: '',
    paymentMethodIds: [],
    financialAccountIds: [],
    status: '',
  };
}

@Component({
  selector: 'app-payments',
  imports: [
    FormsModule,
    RouterLink,
    ExportAlert,
    ExportMenu,
    Modal,
    PaymentFilterSelect,
    LucideEllipsis,
    LucidePlus,
    LucideReceipt,
    LucideSearch,
    LucideSlidersHorizontal,
    LucideWallet,
  ],
  templateUrl: './payments.html',
  host: { class: 'flex min-w-0 flex-1 flex-col gap-5' },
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
  protected readonly matchLabels = {
    PAYER: 'A su nombre',
    CHARGES: 'Cubre sus cargos',
    BOTH: 'A su nombre y cubre sus cargos',
  };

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
  protected readonly page = signal(0);
  protected readonly size = signal(25);
  protected readonly reload = signal(0);
  protected readonly result = signal<PaymentPage | null>(null);
  protected readonly loading = signal(true);
  protected readonly listError = signal('');
  protected readonly methods = signal<NamedPaymentReference[]>([]);
  protected readonly accounts = signal<NamedPaymentReference[]>([]);
  protected readonly optionsError = signal(false);
  protected readonly moreFilters = signal(false);
  protected readonly rowMenu = signal<number | null>(null);
  protected readonly selected = signal<ListedPayment | null>(null);
  protected readonly detail = signal<PaymentDetail | null>(null);
  protected readonly detailError = signal('');
  protected readonly exporting = new ExportRunner((code) =>
    code === 'NOTHING_TO_EXPORT'
      ? { message: 'No hay cobros para exportar con esos filtros.', retryable: false }
      : undefined,
  );
  protected readonly invalidRange = computed(() => {
    const { from, to } = this.filters();
    return !!from && !!to && from > to;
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
      this.result.set(null);
      this.rowMenu.set(null);
      let current = true;
      onCleanup(() => {
        current = false;
      });
      void this.api
        .list(filters, page, size)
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
    if (this.invalidRange() || this.applied() === this.filters()) return;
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

  protected open(item: ListedPayment): void {
    this.rowMenu.set(null);
    this.selected.set(item);
  }

  protected export(format: ExportFormat): void {
    if (this.loading() || !this.result()?.total || this.applied() !== this.filters()) return;
    const filters = this.applied();
    void this.exporting.run(format, () => this.api.export(filters, format));
  }
}
