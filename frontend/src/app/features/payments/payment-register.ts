import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import {
  LucideArrowLeftRight,
  LucideBanknote,
  LucideCheck,
  LucideCircleCheck,
  LucideCircleX,
  LucideCreditCard,
  LucideFileCheck,
  LucideFileText,
  LucideInfo,
  LucideLoaderCircle,
  LucideMinus,
  LucidePower,
  LucideRefreshCw,
  LucideRepeat,
  LucideRotateCcw,
  LucideSmartphone,
  LucideWallet,
  LucideX,
  type LucideIcon,
} from '@lucide/angular';
import { asProblem, problemCode } from '../../core/api/api-problem';
import { DateField } from '../../shared/date-field/date-field';
import { FieldError } from '../../shared/field-error/field-error';
import { ageOn, formatDate, monthName, parseDate, todayIso } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { formatDocument, formatMemberNumber, formatPerson } from '../../shared/format/person';
import { OptionSelect, SelectOption } from '../club-settings/option-select';
import {
  FINANCIAL_ACCOUNT_TYPES,
  FinancialAccount,
  FinancialAccountType,
  FinancialAccountsService,
} from '../financial-accounts/financial-accounts.service';
import { MemberChargesService, PendingCharge } from '../members/member-charges.service';
import { MemberProfile, MembersService } from '../members/members.service';
import { chargeConcept, chargeLabel, shortPeriod } from './charge-label';
import { PayerSearch } from './payer-search';
import { PaymentCheck } from './payment-check';
import { PaymentMemberSearch, pendingLabel } from './payment-member-search';
import { PaymentReceipt, ReceiptLine } from './payment-receipt';
import {
  CheckRequest,
  Payment,
  PaymentMethod,
  PaymentsService,
  PersonReference,
  acceptsAccount,
} from './payments.service';

const ADULT_AGE = 18;

/** El ícono de un medio sale del tipo de cuenta al que va, no de su nombre. */
const METHOD_ICONS: Record<FinancialAccountType, LucideIcon> = {
  CASH: LucideBanknote,
  BANK: LucideArrowLeftRight,
  WALLET: LucideSmartphone,
  CHECKS: LucideFileCheck,
  TO_SETTLE: LucideCreditCard,
};

const ACCOUNT_HELP: Record<FinancialAccountType, string> = {
  CASH: 'Solo cajas, según el medio elegido.',
  BANK: 'Solo cuentas bancarias, según el medio elegido.',
  WALLET: 'Solo billeteras virtuales, según el medio elegido.',
  CHECKS: 'Solo cuentas de cheques, según el medio elegido.',
  TO_SETTLE: 'Solo cuentas a liquidar, según el medio elegido.',
};

/** Por qué el servidor rechazó un cargo agregado. */
type ChargeRejection = 'not-pending' | 'in-debit';

/** Por qué el servidor rechazó el cheque. */
interface CheckRejection {
  /** En el cheque, dos palabras. */
  badge: string;
  /** Arriba del botón. */
  message: string;
  /** Si también se arregla cambiando los cargos. */
  dependsOnCharges: boolean;
}

/** «A», «A y B», «A, B y C». */
function join(parts: string[]): string {
  return parts.length <= 1
    ? (parts[0] ?? '')
    : `${parts.slice(0, -1).join(', ')} y ${parts[parts.length - 1]}`;
}

/**
 * Registrar un pago (US-51): se busca al socio, se eligen sus cargos pendientes
 * y los datos del pago, con el cheque si va a la cartera (US-59), y al confirmar
 * se ve el recibo. Con `?socio=` (desde la ficha) el socio viene elegido. Lo que se ve es una previa: el servidor vuelve
 * a verificar todo y calcula el total al confirmar.
 */
@Component({
  selector: 'app-payment-register',
  imports: [
    DateField,
    FieldError,
    OptionSelect,
    PayerSearch,
    PaymentCheck,
    PaymentMemberSearch,
    PaymentReceipt,
    LucideBanknote,
    LucideCheck,
    LucideCircleCheck,
    LucideCircleX,
    LucideFileText,
    LucideInfo,
    LucideLoaderCircle,
    LucideMinus,
    LucidePower,
    LucideRefreshCw,
    LucideRepeat,
    LucideRotateCcw,
    LucideX,
  ],
  templateUrl: './payment-register.html',
  host: { class: 'flex flex-1 flex-col gap-6 short:gap-4' },
})
export class PaymentRegister {
  private readonly api = inject(PaymentsService);
  private readonly membersApi = inject(MembersService);
  private readonly chargesApi = inject(MemberChargesService);
  private readonly accountsApi = inject(FinancialAccountsService);

  protected readonly today = todayIso();
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPerson = formatPerson;
  protected readonly shortPeriod = shortPeriod;
  protected readonly chargeConcept = chargeConcept;
  protected readonly chargeLabel = chargeLabel;

  protected readonly forbidden = signal(false);

  // ---- Socio y sus cargos ------------------------------------------------------

  protected readonly member = signal<MemberProfile | null>(null);
  protected readonly memberStatus = signal<'idle' | 'loading' | 'error' | 'not-found'>('idle');
  protected readonly charges = signal<PendingCharge[]>([]);
  /** El que se intentó cargar, para reintentar. */
  private requestedMember = '';
  /** Solo vale la última carga. */
  private lastMemberLoad = 0;

  /** `N° 1042 · DNI 38.214.660 · 34 años · 5 cargos pendientes`. */
  protected readonly memberDetail = computed(() => {
    const member = this.member();
    if (!member) {
      return '';
    }
    const { documentType, documentNumber, birthDate } = member.person;
    let standing: string | null = null;
    if (member.leftOn) {
      standing = `Baja ${formatDate(member.leftOn)}`;
    } else if (birthDate) {
      standing = `${ageOn(birthDate, this.today)} años`;
    }
    return [
      formatMemberNumber(member.memberNumber),
      documentNumber ? formatDocument(documentType, documentNumber) : null,
      standing,
      pendingLabel(this.charges().length),
    ]
      .filter((part) => part !== null)
      .join(' · ');
  });

  // ---- Cargos agregados ----------------------------------------------------------

  /** Con los datos del cargo, porque uno rechazado ya no está entre los pendientes. */
  protected readonly added = signal<PendingCharge[]>([]);
  protected readonly rejections = signal<Record<number, ChargeRejection | undefined>>({});
  private readonly addedIds = computed(() => new Set(this.added().map((charge) => charge.id)));

  protected readonly rows = computed(() =>
    this.charges().map((charge) => ({
      charge,
      added: !charge.inDebit && this.addedIds().has(charge.id),
    })),
  );
  private readonly available = computed(() => this.charges().filter((charge) => !charge.inDebit));
  protected readonly canAddAny = computed(() => this.available().length > 0);
  /** Cómo se ve el checkbox del encabezado. */
  protected readonly allAdded = computed<'true' | 'false' | 'mixed'>(() => {
    const added = this.rows().filter((row) => row.added).length;
    return added === 0 ? 'false' : added === this.available().length ? 'true' : 'mixed';
  });
  protected readonly total = computed(
    () => this.added().reduce((cents, charge) => cents + Math.round(charge.amount * 100), 0) / 100,
  );

  protected readonly rejectionMessage = computed(() => {
    const labels = (reason: ChargeRejection) =>
      this.added()
        .filter((charge) => this.rejections()[charge.id] === reason)
        .map((charge) => `${chargeConcept(charge)} de ${shortPeriod(charge.period)}`);
    const gone = labels('not-pending');
    const inDebit = labels('in-debit');
    if (gone.length === 0 && inDebit.length === 0) {
      return null;
    }
    const parts = ['No se registró nada.'];
    if (gone.length > 0) {
      parts.push(
        gone.length === 1
          ? `${gone[0]} ya no está pendiente: lo cobró otra persona mientras tanto o se anuló.`
          : `${join(gone)} ya no están pendientes: los cobró otra persona mientras tanto o se anularon.`,
      );
    }
    if (inDebit.length > 0) {
      parts.push(
        inDebit.length === 1
          ? `${inDebit[0]} está en el débito del mes y no se puede cobrar acá.`
          : `${join(inDebit)} están en el débito del mes y no se pueden cobrar acá.`,
      );
    }
    parts.push(
      gone.length + inDebit.length === 1
        ? 'Quitalo para seguir con el resto.'
        : 'Quitalos para seguir con el resto.',
    );
    return parts.join(' ');
  });

  // ---- Fecha -----------------------------------------------------------------------

  protected readonly dateText = signal(formatDate(this.today));
  private readonly paidOn = computed(() => parseDate(this.dateText()));
  /** Lo que respondió el servidor sobre esta fecha; se borra al cambiarla. */
  private readonly dateRejection = signal<string | null>(null);
  protected readonly dateError = computed(() => {
    const paidOn = this.paidOn();
    if (paidOn === null) {
      return 'Ingresá la fecha del pago.';
    }
    if (paidOn === 'invalid') {
      return 'Ingresá una fecha válida (DD/MM/AAAA).';
    }
    return paidOn > this.today ? this.futureDate() : this.dateRejection();
  });

  // ---- Pagador -----------------------------------------------------------------------

  private readonly suggestedPayer = signal<PersonReference | null>(null);
  /** Cambia con la fecha si para entonces era menor y hoy no. */
  protected readonly payerStatus = signal<'ready' | 'loading' | 'error'>('ready');
  /** `undefined`: se usa el sugerido. `null`: sin pagador. */
  private readonly chosenPayer = signal<PersonReference | null | undefined>(undefined);
  protected readonly changingPayer = signal(false);
  private lastSuggestion = 0;

  protected readonly payer = computed(() => {
    const chosen = this.chosenPayer();
    return chosen === undefined ? this.suggestedPayer() : chosen;
  });
  protected readonly payerName = computed(() => {
    const payer = this.payer();
    return payer ? formatPerson(payer) : 'Sin pagador';
  });
  protected readonly payerHelp = computed(() => {
    const member = this.member();
    if (!member || this.chosenPayer() !== undefined) {
      return null;
    }
    const suggested = this.suggestedPayer();
    if (!suggested) {
      return 'El socio es menor y no tiene responsable primario. Con «Cambiar» podés elegir a alguien.';
    }
    if (suggested.id !== member.person.id) {
      return 'Sugerido: es el responsable primario del socio, que es menor de edad.';
    }
    return member.person.birthDate
      ? 'Sugerido: es el socio y es mayor de edad.'
      : 'Sugerido: es el socio.';
  });

  // ---- Medio y cuenta ------------------------------------------------------------------

  private readonly methods = signal<PaymentMethod[]>([]);
  private readonly accounts = signal<FinancialAccount[]>([]);
  protected readonly optionsStatus = signal<'loading' | 'ready' | 'error'>('loading');
  /** Se guardan enteros: si se desactivan mientras tanto, se siguen viendo con su nombre. */
  protected readonly method = signal<PaymentMethod | null>(null);
  protected readonly account = signal<FinancialAccount | null>(null);
  protected readonly methodError = signal<string | null>(null);
  protected readonly accountError = signal<string | null>(null);

  protected readonly methodOptions = computed<SelectOption[]>(() =>
    this.methods()
      .filter((method) => method.isActive)
      .map((method) => ({
        id: method.id,
        label: method.name,
        icon: method.financialAccountType
          ? METHOD_ICONS[method.financialAccountType]
          : LucideWallet,
        help:
          method.financialAccountType === 'CHECKS'
            ? 'Los datos del cheque se cargan aparte.'
            : undefined,
      })),
  );
  protected readonly accountOptions = computed<SelectOption[]>(() => {
    const method = this.method();
    return method
      ? this.accounts()
          .filter((account) => account.isActive && acceptsAccount(method, account.accountType))
          .map((account) => ({
            id: account.id,
            label: account.name,
            icon: FINANCIAL_ACCOUNT_TYPES[account.accountType].icon,
          }))
      : [];
  });
  protected readonly accountHelp = computed(() => {
    const type = this.method()?.financialAccountType;
    return type ? ACCOUNT_HELP[type] : null;
  });

  // ---- Cheque ----------------------------------------------------------------------------

  /** Lo decide el tipo de la cuenta, no el nombre del medio. */
  protected readonly needsCheck = computed(() => this.account()?.accountType === 'CHECKS');
  protected readonly check = signal<CheckRequest | null>(null);
  protected readonly replacingCheck = signal(false);
  protected readonly checkRejection = signal<CheckRejection | null>(null);
  /** El número del que se quitó al cambiar de medio, hasta que se elige la cuenta. */
  protected readonly removedCheck = signal<string | null>(null);
  private readonly checkReady = computed(
    () =>
      !this.needsCheck() ||
      (this.check() !== null && !this.replacingCheck() && this.checkRejection() === null),
  );

  // ---- Confirmar -------------------------------------------------------------------------

  protected readonly saving = signal(false);
  protected readonly failure = signal<string | null>(null);
  protected readonly receipt = signal<{ payment: Payment; lines: ReceiptLine[] } | null>(null);
  /** Lo que se muestra arriba del botón cuando no se registró. */
  protected readonly alert = computed(
    () => this.rejectionMessage() ?? this.checkRejection()?.message ?? this.failure(),
  );

  protected readonly canConfirm = computed(
    () =>
      this.member() !== null &&
      this.added().length > 0 &&
      this.rejectionMessage() === null &&
      this.dateError() === null &&
      this.payerReady() &&
      this.method() !== null &&
      this.account() !== null &&
      this.methodError() === null &&
      this.accountError() === null &&
      this.checkReady() &&
      !this.saving(),
  );
  /** Si se eligió a mano, la sugerencia ya no importa. */
  private readonly payerReady = computed(
    () =>
      !this.changingPayer() && (this.chosenPayer() !== undefined || this.payerStatus() === 'ready'),
  );

  constructor() {
    void this.loadOptions();
    const memberId = inject(ActivatedRoute).snapshot.queryParamMap.get('socio');
    if (memberId) {
      void this.loadMember(memberId);
    }
  }

  // ---- Socio y sus cargos ------------------------------------------------------

  /** Al cambiar de socio se empieza de nuevo: un cobro es de un solo socio. */
  protected async loadMember(id: string | number): Promise<void> {
    const load = ++this.lastMemberLoad;
    this.requestedMember = String(id);
    this.clearMember();
    this.memberStatus.set('loading');
    try {
      const member = await this.membersApi.profile(this.requestedMember);
      const pending = await this.chargesApi.pending(member.id, this.suggestionDate());
      if (load !== this.lastMemberLoad) {
        return;
      }
      this.charges.set(pending.items);
      this.suggestedPayer.set(pending.suggestedPayer);
      this.member.set(member);
      this.memberStatus.set('idle');
      // La fecha pudo cambiar mientras cargaba.
      void this.refreshSuggestion(pending.suggestedPayer);
    } catch (error) {
      if (load !== this.lastMemberLoad) {
        return;
      }
      switch (problemCode(error)) {
        case 'FORBIDDEN':
          this.forbidden.set(true);
          break;
        case 'MEMBER_NOT_FOUND':
        // La dirección no tiene un número de ficha válido (`?socio=abc`).
        case 'VALIDATION_ERROR':
          this.memberStatus.set('not-found');
          break;
        default:
          this.memberStatus.set('error');
      }
    }
  }

  protected retryMember(): void {
    void this.loadMember(this.requestedMember);
  }

  private clearMember(): void {
    this.member.set(null);
    this.memberStatus.set('idle');
    this.charges.set([]);
    this.added.set([]);
    this.rejections.set({});
    this.lastSuggestion++;
    this.suggestedPayer.set(null);
    this.payerStatus.set('ready');
    this.chosenPayer.set(undefined);
    this.changingPayer.set(false);
    this.chargesChanged();
  }

  // ---- Cargos agregados ----------------------------------------------------------

  protected toggle(charge: PendingCharge): void {
    if (this.addedIds().has(charge.id)) {
      this.remove(charge.id);
    } else if (!charge.inDebit) {
      this.setAdded([...this.added(), charge]);
    }
  }

  protected toggleAll(): void {
    if (this.allAdded() === 'true') {
      this.setAdded(this.added().filter((charge) => this.rejections()[charge.id]));
    } else {
      const ids = this.addedIds();
      this.setAdded([...this.added(), ...this.available().filter((charge) => !ids.has(charge.id))]);
    }
  }

  protected remove(id: number): void {
    this.setAdded(this.added().filter((charge) => charge.id !== id));
  }

  /** En el mismo orden que la lista: del período más viejo al más reciente. */
  private setAdded(charges: PendingCharge[]): void {
    this.added.set(
      [...charges].sort(
        (a, b) => a.period.year - b.period.year || a.period.month - b.period.month || a.id - b.id,
      ),
    );
    this.chargesChanged();
  }

  /** Con otros cargos cambia el total: el cheque que no cerraba puede cerrar. */
  private chargesChanged(): void {
    this.failure.set(null);
    if (this.checkRejection()?.dependsOnCharges) {
      this.checkRejection.set(null);
    }
  }

  // ---- Fecha y pagador -----------------------------------------------------------

  protected editDate(text: string): void {
    if (text === this.dateText()) {
      return;
    }
    const before = this.suggestionDate();
    this.dateText.set(text);
    this.dateRejection.set(null);
    this.failure.set(null);
    const date = this.suggestionDate();
    if (
      this.member() &&
      (this.payerStatus() !== 'ready' || this.isMinorOn(before) !== this.isMinorOn(date))
    ) {
      void this.suggestPayer();
    }
  }

  /** La fecha con que se sugiere el pagador: mientras la escrita no sirva, hoy. */
  private suggestionDate(): string {
    const paidOn = this.paidOn();
    return paidOn === null || paidOn === 'invalid' || paidOn > this.today ? this.today : paidOn;
  }

  private isMinorOn(date: string): boolean {
    const birthDate = this.member()?.person.birthDate;
    return !!birthDate && ageOn(birthDate, date) < ADULT_AGE;
  }

  /** Vuelve a pedirla si la que llegó no corresponde a la edad en la fecha que quedó escrita. */
  private async refreshSuggestion(current: PersonReference | null): Promise<void> {
    const isMember = current?.id === this.member()?.person.id;
    if (isMember === this.isMinorOn(this.suggestionDate())) {
      await this.suggestPayer();
    }
  }

  private async suggestPayer(): Promise<void> {
    const member = this.member();
    if (!member) {
      return;
    }
    const load = ++this.lastSuggestion;
    this.payerStatus.set('loading');
    try {
      const pending = await this.chargesApi.pending(member.id, this.suggestionDate());
      if (load === this.lastSuggestion) {
        this.suggestedPayer.set(pending.suggestedPayer);
        this.payerStatus.set('ready');
      }
    } catch {
      if (load === this.lastSuggestion) {
        this.payerStatus.set('error');
      }
    }
  }

  protected choosePayer(payer: PersonReference | null): void {
    this.chosenPayer.set(payer);
    this.changingPayer.set(false);
    this.failure.set(null);
  }

  // ---- Medio y cuenta ----------------------------------------------------------------

  protected async loadOptions(): Promise<void> {
    this.optionsStatus.set('loading');
    try {
      await this.fetchOptions();
      this.optionsStatus.set('ready');
    } catch (error) {
      if (problemCode(error) === 'FORBIDDEN') {
        this.forbidden.set(true);
      }
      this.optionsStatus.set('error');
    }
  }

  private async fetchOptions(): Promise<void> {
    const [methods, accounts] = await Promise.all([this.api.methods(), this.accountsApi.list()]);
    this.methods.set(methods);
    this.accounts.set(accounts);
  }

  /**
   * La cuenta elegida queda solo si el medio nuevo la admite. Con un cheque
   * cargado, el cheque se quita y la cuenta se elige siempre de nuevo.
   */
  protected chooseMethod(id: number): void {
    const method = this.methods().find((m) => m.id === id) ?? null;
    this.method.set(method);
    this.methodError.set(null);
    this.failure.set(null);
    const check = this.check();
    if (check) {
      this.setCheck(null);
      this.removedCheck.set(check.number);
    }
    const account = this.account();
    if (account && method && (check || !acceptsAccount(method, account.accountType))) {
      this.account.set(null);
      this.accountError.set(null);
    }
  }

  protected chooseAccount(id: number): void {
    this.account.set(this.accounts().find((a) => a.id === id) ?? null);
    this.accountError.set(null);
    this.removedCheck.set(null);
    this.failure.set(null);
  }

  // ---- Cheque --------------------------------------------------------------------------

  protected setCheck(check: CheckRequest | null): void {
    this.check.set(check);
    this.replacingCheck.set(false);
    this.checkRejection.set(null);
    this.failure.set(null);
  }

  // ---- Confirmar -----------------------------------------------------------------------

  protected async confirm(): Promise<void> {
    const member = this.member();
    const method = this.method();
    const account = this.account();
    const paidOn = this.paidOn();
    if (!this.canConfirm() || !member || !method || !account || !paidOn || paidOn === 'invalid') {
      return;
    }
    const added = this.added();
    this.failure.set(null);
    this.saving.set(true);
    try {
      const payment = await this.api.register({
        memberId: member.id,
        chargeIds: added.map((charge) => charge.id),
        payerPersonId: this.payer()?.id ?? null,
        paymentMethodId: method.id,
        financialAccountId: account.id,
        paidOn,
        check: this.check(),
      });
      this.receipt.set({ payment, lines: this.receiptLines(payment, added) });
    } catch (error) {
      await this.reject(error);
    } finally {
      this.saving.set(false);
    }
  }

  /** El importe y el concepto son los que quedaron registrados; el período, el del cargo. */
  private receiptLines(payment: Payment, added: PendingCharge[]): ReceiptLine[] {
    return payment.charges.map(({ id, description, amount }) => {
      const period = added.find((charge) => charge.id === id)?.period;
      return {
        id,
        amount,
        concept: period ? chargeConcept({ description, period }) : description,
        period: period ? shortPeriod(period) : '',
      };
    });
  }

  /** Muestra cada rechazo donde se corrige y vuelve a leer lo que cambió mientras tanto. */
  private async reject(error: unknown): Promise<void> {
    const problem = asProblem(error);
    const details = problem?.details ?? {};
    switch (problem?.code) {
      case 'FUTURE_PAYMENT_DATE':
        this.dateRejection.set(this.futureDate());
        return;
      case 'ACCOUNTING_PERIOD_CLOSED':
        this.dateRejection.set(
          `${monthName(Number(details['month']))} ${details['year']} ya está cerrado en contabilidad. Usá una fecha de un mes abierto.`,
        );
        return;
      case 'PAYMENT_METHOD_INACTIVE':
        this.methodError.set('Este medio se desactivó mientras cargabas el cobro. Elegí otro.');
        return this.refreshOptions();
      case 'FINANCIAL_ACCOUNT_INACTIVE':
        this.accountError.set('Esta cuenta se desactivó mientras cargabas el cobro. Elegí otra.');
        return this.refreshOptions();
      case 'ACCOUNT_TYPE_MISMATCH':
        this.accountError.set('El medio elegido no admite esta cuenta. Elegí otra.');
        return this.refreshOptions();
      case 'CHARGE_IN_DEBIT':
        this.markRejected(details['chargeIds'], 'in-debit');
        return this.refreshCharges();
      case 'CHARGE_NOT_PENDING':
        this.markRejected(details['chargeIds'], 'not-pending');
        return this.refreshCharges();
      case 'CHECK_AMOUNT_MISMATCH':
        this.rejectCheck('No cierra', this.mismatch(Number(details['totalAmount'])), true);
        return this.refreshCharges();
      case 'DUPLICATE_CHECK':
        this.rejectCheck(
          'Ya registrado',
          `El cheque N° ${this.check()?.number} del ${this.check()?.bank} ya está registrado. Reemplazalo por otro.`,
        );
        return;
      case 'CHECK_EXPIRED':
        this.rejectCheck(
          'Vencido',
          'El cheque está vencido: la fecha de pago es de hace más de 30 días. Reemplazalo por otro.',
        );
        return;
      case 'FORBIDDEN':
        this.forbidden.set(true);
        return;
      case 'MEMBER_NOT_FOUND':
        this.failure.set('No se registró nada. El socio ya no existe.');
        return;
      case 'VALIDATION_ERROR':
        this.failure.set(
          'No se registró nada. Algún dato ya no es válido: revisalo y probá de nuevo.',
        );
        return this.refreshCharges();
      default:
        // Sin respuesta del servidor no se sabe si quedó registrado.
        this.failure.set(
          'No pudimos confirmar el cobro. Antes de volver a intentar, revisá que los cargos sigan pendientes.',
        );
        return this.refreshCharges();
    }
  }

  private rejectCheck(badge: string, reason: string, dependsOnCharges = false): void {
    const message = `No se registró nada. ${reason}`;
    this.checkRejection.set({ badge, message, dependsOnCharges });
  }

  /** El total es el del servidor: puede no ser el de la pantalla si un cargo se revaluó. */
  private mismatch(total: number): string {
    const amount = this.check()?.amount ?? 0;
    const difference = formatMoney(Math.abs(total - amount));
    return (
      `El cheque es de ${formatMoney(amount)} y el total del cobro es ${formatMoney(total)}: ` +
      `${amount < total ? 'faltan' : 'sobran'} ${difference}. Reemplazá el cheque o ajustá los cargos.`
    );
  }

  private futureDate(): string {
    return `La fecha no puede ser posterior a hoy (${formatDate(this.today)}).`;
  }

  private markRejected(ids: unknown, reason: ChargeRejection): void {
    const marked = Object.fromEntries((ids as number[]).map((id) => [id, reason]));
    this.rejections.update((rejections) => ({ ...rejections, ...marked }));
  }

  /** Si falla, quedan las opciones que había: el servidor vuelve a verificar. */
  private async refreshOptions(): Promise<void> {
    try {
      await this.fetchOptions();
    } catch {
      // Ya se informó el rechazo.
    }
  }

  /** Trae los pendientes de nuevo. Los agregados toman el importe actual, por si se revaluaron. */
  private async refreshCharges(): Promise<void> {
    const member = this.member();
    if (!member) {
      return;
    }
    try {
      const { items } = await this.chargesApi.pending(member.id, this.suggestionDate());
      if (this.member() !== member) {
        return;
      }
      this.charges.set(items);
      const current = new Map(items.map((charge) => [charge.id, charge]));
      this.added.update((added) => added.map((charge) => current.get(charge.id) ?? charge));
      this.markRejected(
        this.added()
          .filter((charge) => !current.has(charge.id))
          .map((charge) => charge.id),
        'not-pending',
      );
      this.markRejected(
        this.added()
          .filter((charge) => current.get(charge.id)?.inDebit)
          .map((charge) => charge.id),
        'in-debit',
      );
    } catch {
      // Ya se informó el rechazo.
    }
  }

  /** Todo como al abrir la pantalla, sin socio. */
  protected startOver(): void {
    this.lastMemberLoad++;
    this.clearMember();
    this.receipt.set(null);
    this.dateText.set(formatDate(this.today));
    this.dateRejection.set(null);
    this.method.set(null);
    this.account.set(null);
    this.methodError.set(null);
    this.accountError.set(null);
    this.setCheck(null);
    this.removedCheck.set(null);
    void this.loadOptions();
  }
}
