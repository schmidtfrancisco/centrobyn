import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import {
  LucideArrowDownLeft,
  LucideArrowUpRight,
  LucideCheck,
  LucideCircleCheck,
  LucideCircleX,
  LucidePlus,
  LucideScrollText,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { AuthService } from '../../core/auth/auth.service';
import { DateField } from '../../shared/date-field/date-field';
import { formatDate, parseDate, todayIso } from '../../shared/format/date';
import { formatAmount, formatMoney, parseMoney } from '../../shared/format/money';
import { Account, AccountsService } from '../accounts/accounts.service';
import { IncomeAccountSelect } from '../disciplines/income-account-select';
import {
  FinancialAccount,
  FinancialAccountsService,
} from '../financial-accounts/financial-accounts.service';
import { acceptsAccount, PaymentMethod, PaymentsService } from '../payments/payments.service';
import { FinancialAccountSelect } from '../reports/financial-account-select';
import { ThirdPartiesService } from '../third-parties/third-parties.service';
import {
  CashDirection,
  CashTransaction,
  CashTransactionsService,
  FiscalDocumentType,
} from './cash-transactions.service';
import { CashThirdPartySelect } from './third-party-select';

const DOCUMENT_TYPES = {
  FACTURA_A: 'Factura A',
  FACTURA_B: 'Factura B',
  FACTURA_C: 'Factura C',
  RECIBO: 'Recibo',
  TICKET: 'Ticket',
} satisfies Record<FiscalDocumentType, string>;

@Component({
  selector: 'app-cash-transaction-register',
  imports: [
    DateField,
    IncomeAccountSelect,
    FinancialAccountSelect,
    CashThirdPartySelect,
    RouterLink,
    LucideArrowDownLeft,
    LucideArrowUpRight,
    LucideCheck,
    LucideCircleCheck,
    LucideCircleX,
    LucidePlus,
    LucideScrollText,
    LucideX,
  ],
  templateUrl: './cash-transaction-register.html',
  styleUrl: './cash-transaction-register.css',
})
export class CashTransactionRegister {
  private readonly route = inject(ActivatedRoute);
  private readonly auth = inject(AuthService);
  private readonly accountsService = inject(AccountsService);
  private readonly financialAccountsService = inject(FinancialAccountsService);
  private readonly payments = inject(PaymentsService);
  private readonly thirdParties = inject(ThirdPartiesService);
  private readonly transactions = inject(CashTransactionsService);

  protected readonly direction: CashDirection = this.route.snapshot.data['direction'];
  protected readonly isExpense = this.direction === 'EXPENSE';
  protected readonly noun = this.isExpense ? 'pago' : 'ingreso';
  protected readonly title = this.isExpense ? 'Registrar pago' : 'Registrar ingreso';
  protected readonly canRegister = computed(() =>
    this.auth
      .user()
      ?.roles.some((role) => role === 'STAFF' || role === 'ADMIN' || role === 'ACCOUNTANT'),
  );
  protected readonly documentTypes = Object.entries(DOCUMENT_TYPES);
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly today = signal(todayIso());
  protected readonly primaryButton =
    'inline-flex h-10 items-center justify-center gap-2 rounded-md bg-neutral-900 px-4 text-sm font-semibold text-white hover:bg-neutral-700 disabled:cursor-default disabled:bg-neutral-200 disabled:text-neutral-500';
  protected readonly secondaryButton =
    'inline-flex h-10 items-center justify-center gap-2 rounded-md border border-neutral-200 bg-white px-4 text-sm font-semibold hover:bg-neutral-50';

  protected readonly status = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly accounts = signal<Account[]>([]);
  private readonly financialAccounts = signal<FinancialAccount[]>([]);
  protected readonly methods = signal<PaymentMethod[]>([]);

  protected readonly dateText = signal(formatDate(this.today()));
  protected readonly description = signal('');
  protected readonly amountText = signal('');
  protected readonly resultAccountId = signal<number | null>(null);
  protected readonly methodKey = signal('');
  protected readonly financialAccountId = signal<number | null>(null);
  protected readonly thirdParty = signal<{ id: number; legalName: string } | null>(null);
  protected readonly thirdPartyName = signal('');
  protected readonly documentType = signal('');
  protected readonly documentNumber = signal('');
  protected readonly documentDateText = signal('');
  protected readonly preselecting = signal(false);
  protected readonly thirdPartyWarning = signal('');
  protected readonly saving = signal(false);
  protected readonly saved = signal<CashTransaction | null>(null);
  protected readonly error = signal('');

  protected readonly resultAccount = computed(
    () =>
      this.accounts().find(
        (account) =>
          account.id === this.resultAccountId() &&
          account.isActive &&
          account.isPostable &&
          account.accountType === this.direction,
      ) ?? null,
  );
  private readonly method = computed(() =>
    this.methods().find((method) => String(method.id) === this.methodKey()),
  );
  protected readonly needsCheck = computed(
    () => this.methodKey() === 'own-check' || this.method()?.financialAccountType === 'CHECKS',
  );
  protected readonly financialHelp = computed(() => {
    if (this.needsCheck()) return 'El registro con cheques todavía no está disponible.';
    const method = this.method();
    if (!method) return 'Elegí primero el medio de pago.';
    if (!this.eligibleAccounts().length)
      return 'No hay cuentas activas compatibles con este medio.';
    switch (method.financialAccountType) {
      case 'BANK':
        return 'Solo cuentas bancarias, según el medio elegido.';
      case 'CASH':
        return 'Solo cuentas de caja, según el medio elegido.';
      case 'WALLET':
        return 'Solo billeteras virtuales, según el medio elegido.';
      case 'TO_SETTLE':
        return 'Solo cuentas a liquidar, según el medio elegido.';
      default:
        return 'Elegí la cuenta financiera del movimiento.';
    }
  });
  protected readonly eligibleAccounts = computed(() => {
    const method = this.method();
    return method && !this.needsCheck()
      ? this.financialAccounts().filter(
          (account) => account.isActive && acceptsAccount(method, account.accountType),
        )
      : [];
  });
  private readonly financialAccount = computed(() =>
    this.eligibleAccounts().find((account) => account.id === this.financialAccountId()),
  );

  protected readonly date = computed(() => parseDate(this.dateText()));
  private readonly amount = computed(() => parseMoney(this.amountText()));
  protected readonly dateError = computed(() => {
    const date = this.date();
    if (date === 'invalid') return 'Ingresá una fecha válida.';
    if (date && date > this.today()) return 'La fecha no puede ser posterior a hoy.';
    return '';
  });
  protected readonly amountError = computed(() => {
    const amount = this.amount();
    if (amount === 'invalid') return 'Ingresá un importe válido con hasta dos decimales.';
    if (amount !== null && amount <= 0) return 'El importe tiene que ser mayor a cero.';
    return '';
  });
  private readonly documentDate = computed(() => parseDate(this.documentDateText()));
  protected readonly documentDateError = computed(() => {
    const date = this.date();
    const documentDate = this.documentDate();
    if (documentDate === 'invalid') return 'Ingresá una fecha válida.';
    if (date && date !== 'invalid' && documentDate && documentDate > date) {
      return 'La fecha del comprobante no puede ser posterior a la del pago.';
    }
    return '';
  });
  protected readonly hasDocument = computed(
    () =>
      this.isExpense &&
      !!(this.documentType() || this.documentNumber().trim() || this.documentDateText()),
  );
  protected readonly canSubmit = computed(
    () =>
      this.canRegister() &&
      this.status() === 'ready' &&
      !this.saving() &&
      !this.saved() &&
      !this.preselecting() &&
      !!this.date() &&
      !this.dateError() &&
      !!this.description().trim() &&
      this.amount() !== null &&
      !this.amountError() &&
      !!this.resultAccount() &&
      !!this.method() &&
      !this.needsCheck() &&
      !!this.financialAccount() &&
      (!this.hasDocument() ||
        (!!this.documentType() &&
          !!this.documentNumber().trim() &&
          !!this.documentDate() &&
          !this.documentDateError())),
  );

  constructor() {
    if (!this.canRegister()) return;
    void this.loadOptions();
    const id = Number(this.route.snapshot.queryParamMap.get('tercero'));
    if (this.isExpense && Number.isInteger(id) && id > 0 && id <= 2147483647) {
      void this.preselectThirdParty(id);
    }
  }

  protected async loadOptions(): Promise<void> {
    this.status.set('loading');
    try {
      const [accounts, financial, methods] = await Promise.all([
        this.accountsService.list(),
        this.financialAccountsService.list(),
        this.payments.methods(),
      ]);
      this.accounts.set(accounts);
      this.financialAccounts.set(financial);
      this.methods.set(methods.filter((method) => method.isActive));
      if (this.resultAccountId() !== null && !this.resultAccount()) this.resultAccountId.set(null);
      if (this.methodKey() !== 'own-check' && !this.method()) this.methodKey.set('');
      if (!this.financialAccount()) this.financialAccountId.set(null);
      this.status.set('ready');
    } catch {
      this.status.set('error');
    }
  }

  private async preselectThirdParty(id: number): Promise<void> {
    this.preselecting.set(true);
    try {
      const party = await this.thirdParties.get(id);
      if (party.isActive) {
        this.thirdParty.set(party);
      } else {
        this.thirdPartyWarning.set('El tercero está desactivado. Podés elegir otra contraparte.');
      }
    } catch {
      this.thirdPartyWarning.set(
        'No pudimos cargar el tercero. Podés buscarlo o elegir otra contraparte.',
      );
    } finally {
      this.preselecting.set(false);
    }
  }

  protected methodChanged(value: string): void {
    this.methodKey.set(value);
    if (!this.financialAccount()) {
      this.financialAccountId.set(null);
    }
  }

  protected partyChanged(party: { id: number; legalName: string } | null): void {
    this.thirdParty.set(party);
    this.thirdPartyWarning.set('');
    if (party) this.thirdPartyName.set('');
  }

  protected partyNameChanged(name: string): void {
    this.thirdPartyName.set(name);
    if (name.trim()) this.partyChanged(null);
  }

  protected formatEnteredAmount(): void {
    const amount = this.amount();
    if (typeof amount === 'number') this.amountText.set(formatAmount(amount));
  }

  protected async register(event: Event): Promise<void> {
    event.preventDefault();
    const date = this.date();
    const amount = this.amount();
    const result = this.resultAccount();
    const method = this.method();
    const financial = this.financialAccount();
    if (
      !this.canSubmit() ||
      !date ||
      date === 'invalid' ||
      typeof amount !== 'number' ||
      !result ||
      !method ||
      !financial
    )
      return;

    const documentDate = this.documentDate();
    const document =
      this.hasDocument() && documentDate && documentDate !== 'invalid'
        ? {
            type: this.documentType() as FiscalDocumentType,
            number: this.documentNumber().trim(),
            date: documentDate,
          }
        : null;

    this.error.set('');
    this.saving.set(true);
    try {
      this.saved.set(
        await this.transactions.register({
          direction: this.direction,
          date,
          amount,
          description: this.description().trim(),
          resultAccountId: result.id,
          financialAccountId: financial.id,
          paymentMethodId: method.id,
          thirdPartyId: this.thirdParty()?.id ?? null,
          thirdPartyName: this.thirdPartyName().trim() || null,
          document,
        }),
      );
    } catch (error) {
      const problem = asProblem(error);
      this.error.set(problem?.title ?? 'No pudimos registrar el movimiento. Volvé a intentarlo.');
      if (problem?.code === 'THIRD_PARTY_INACTIVE') this.partyChanged(null);
      if (
        problem &&
        [
          'INVALID_ACCOUNT',
          'PAYMENT_METHOD_INACTIVE',
          'FINANCIAL_ACCOUNT_INACTIVE',
          'ACCOUNT_TYPE_MISMATCH',
        ].includes(problem.code)
      ) {
        await this.loadOptions();
      }
    } finally {
      this.saving.set(false);
    }
  }

  protected registerAnother(): void {
    this.today.set(todayIso());
    this.dateText.set(formatDate(this.today()));
    this.description.set('');
    this.amountText.set('');
    this.resultAccountId.set(null);
    this.methodKey.set('');
    this.financialAccountId.set(null);
    this.partyChanged(null);
    this.thirdPartyName.set('');
    this.documentType.set('');
    this.documentNumber.set('');
    this.documentDateText.set('');
    this.error.set('');
    this.saved.set(null);
  }
}
