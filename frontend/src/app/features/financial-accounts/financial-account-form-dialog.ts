import {
  Component,
  ElementRef,
  OnInit,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import {
  LucideCheck,
  LucideChevronDown,
  LucideCircleX,
  LucidePencil,
  LucidePlus,
  LucideSave,
  LucideSearch,
  LucideWallet,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { Modal } from '../../shared/modal/modal';
import { Account, AccountsService } from '../accounts/accounts.service';
import {
  FINANCIAL_ACCOUNT_TYPES,
  FinancialAccount,
  FinancialAccountType,
  FinancialAccountsService,
} from './financial-accounts.service';
import {
  INVALID_ACCOUNT_MESSAGES,
  InvalidAccountReason,
  invalidReason,
  planAccountOptions,
} from './plan-account-options';

/** Cuenta financiera que ya tiene el código, según el 409 de la API. */
interface Duplicate {
  code: string;
  name: string;
}

type Field = 'name' | 'accountType' | 'accountId';

/** Dónde se dibuja el desplegable de la cuenta del plan (fijo, para que el cuerpo del modal no lo corte). */
interface PickerPosition {
  left: number;
  width: number;
  top: number | null;
  bottom: number | null;
}

/**
 * Modal «Nueva cuenta» y «Editar cuenta» de cuentas financieras. El tipo de
 * una cuenta con movimientos no se puede cambiar. La cuenta del plan se elige
 * entre las activas, imputables y de activo; el servidor lo vuelve a verificar
 * al confirmar.
 */
@Component({
  selector: 'app-financial-account-form-dialog',
  imports: [
    Modal,
    LucideCheck,
    LucideChevronDown,
    LucideCircleX,
    LucidePlus,
    LucideSave,
    LucideSearch,
    LucideX,
  ],
  templateUrl: './financial-account-form-dialog.html',
  host: {
    '(document:mousedown)': 'onDocumentMouseDown($event)',
    '(window:resize)': 'closePicker()',
  },
})
export class FinancialAccountFormDialog implements OnInit {
  private readonly api = inject(FinancialAccountsService);
  private readonly accountsApi = inject(AccountsService);

  /** Cuenta a editar; sin ella, es un alta. */
  readonly financialAccount = input<FinancialAccount | null>(null);

  readonly saved = output<FinancialAccount>();
  readonly closed = output<void>();

  protected readonly types = FINANCIAL_ACCOUNT_TYPES;
  protected readonly typeOptions = Object.entries(FINANCIAL_ACCOUNT_TYPES).map(([value, type]) => ({
    value: value as FinancialAccountType,
    label: type.label,
  }));
  protected readonly icons = { create: LucideWallet, edit: LucidePencil };

  private readonly trigger = viewChild<ElementRef<HTMLElement>>('trigger');
  private readonly listbox = viewChild<ElementRef<HTMLElement>>('listbox');
  private readonly searchInput = viewChild<ElementRef<HTMLInputElement>>('searchInput');

  // ---- Campos ------------------------------------------------------------

  protected readonly name = signal('');
  protected readonly code = signal('');
  protected readonly accountType = signal<FinancialAccountType | null>(null);
  protected readonly accountId = signal<number | null>(null);

  /** Campos que la persona ya recorrió: recién ahí se marca si faltan. */
  private readonly touched = signal<ReadonlySet<Field>>(new Set());

  // ---- Estado ------------------------------------------------------------

  protected readonly planAccounts = signal<Account[]>([]);
  protected readonly planStatus = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly saving = signal(false);
  protected readonly failed = signal(false);
  protected readonly codeDuplicate = signal<Duplicate | null>(null);
  /** Motivo con el que el servidor rechazó la cuenta del plan elegida. */
  protected readonly accountRejected = signal<InvalidAccountReason | null>(null);
  /** El servidor rechazó el cambio de tipo: la cuenta recibió movimientos mientras se editaba. */
  private readonly typeRejected = signal(false);

  protected readonly isEdit = computed(() => this.financialAccount() !== null);

  /** Una cuenta con movimientos, anulados o no, no cambia de tipo. */
  protected readonly typeLocked = computed(
    () => (this.financialAccount()?.hasMovements ?? false) || this.typeRejected(),
  );

  /** La cuenta del plan elegida, con sus datos al día si ya se cargó el plan. */
  protected readonly selectedAccount = computed(() => {
    const id = this.accountId();
    if (id === null) {
      return null;
    }
    const fromPlan = this.planAccounts().find((a) => a.id === id);
    if (fromPlan) {
      return { numberCode: fromPlan.numberCode, name: fromPlan.name };
    }
    const own = this.financialAccount()?.account;
    return own?.id === id ? { numberCode: own.numberCode, name: own.name } : null;
  });

  /** Por qué la cuenta del plan elegida no se puede usar; `null` si se puede. */
  protected readonly accountProblem = computed<InvalidAccountReason | null>(() => {
    const rejected = this.accountRejected();
    if (rejected) {
      return rejected;
    }
    const account = this.planAccounts().find((a) => a.id === this.accountId());
    return account ? invalidReason(account) : null;
  });

  protected readonly accountMessages = INVALID_ACCOUNT_MESSAGES;

  private readonly missingFields = computed(() => {
    const fields: Field[] = [];
    if (!this.name().trim()) {
      fields.push('name');
    }
    if (this.accountType() === null) {
      fields.push('accountType');
    }
    if (this.accountId() === null) {
      fields.push('accountId');
    }
    return fields;
  });

  protected showMissing(field: Field): boolean {
    return this.touched().has(field) && this.missingFields().includes(field);
  }

  private readonly changed = computed(() => {
    const original = this.financialAccount();
    if (!original) {
      return true;
    }
    return (
      this.name().trim() !== original.name ||
      (this.code().trim() || null) !== original.code ||
      this.accountType() !== original.accountType ||
      this.accountId() !== original.account.id
    );
  });

  protected readonly canSubmit = computed(
    () =>
      !this.saving() &&
      this.missingFields().length === 0 &&
      this.codeDuplicate() === null &&
      this.accountProblem() === null &&
      this.changed(),
  );

  // ---- Selector de cuenta del plan ---------------------------------------

  protected readonly pickerOpen = signal(false);
  protected readonly pickerPosition = signal<PickerPosition | null>(null);
  protected readonly search = signal('');
  protected readonly activeId = signal<number | null>(null);

  protected readonly options = computed(() =>
    planAccountOptions(this.planAccounts(), this.search()),
  );

  private readonly selectableIds = computed(() =>
    this.options()
      .filter((o) => o.selectable)
      .map((o) => o.account.id),
  );

  ngOnInit(): void {
    const account = this.financialAccount();
    if (account) {
      this.name.set(account.name);
      this.code.set(account.code ?? '');
      this.accountType.set(account.accountType);
      this.accountId.set(account.account.id);
    }
    void this.loadPlan();
  }

  private async loadPlan(): Promise<void> {
    try {
      this.planAccounts.set(await this.accountsApi.list());
      this.planStatus.set('ready');
    } catch {
      this.planStatus.set('error');
    }
  }

  // ---- Edición de campos -------------------------------------------------

  protected touch(field: Field): void {
    this.touched.update((set) => new Set(set).add(field));
  }

  protected onName(value: string): void {
    this.name.set(value);
  }

  protected onCode(value: string): void {
    this.code.set(value);
    this.codeDuplicate.set(null);
  }

  protected onType(value: string): void {
    this.accountType.set(value ? (value as FinancialAccountType) : null);
  }

  // ---- Selector ----------------------------------------------------------

  protected togglePicker(): void {
    if (this.pickerOpen()) {
      this.closePicker();
      return;
    }
    const trigger = this.trigger()?.nativeElement;
    if (!trigger) {
      return;
    }
    // Abre hacia donde haya más lugar.
    const rect = trigger.getBoundingClientRect();
    const below = window.innerHeight - rect.bottom;
    this.pickerPosition.set({
      left: rect.left,
      width: rect.width,
      top: below >= 320 || below >= rect.top ? rect.bottom + 4 : null,
      bottom: below >= 320 || below >= rect.top ? null : window.innerHeight - rect.top + 4,
    });
    this.search.set('');
    this.activeId.set(this.accountId() ?? this.selectableIds()[0] ?? null);
    this.pickerOpen.set(true);
    setTimeout(() => this.searchInput()?.nativeElement.focus());
  }

  protected closePicker(): void {
    if (this.pickerOpen()) {
      this.pickerOpen.set(false);
      this.touch('accountId');
    }
  }

  /** Un clic fuera del selector lo cierra. */
  protected onDocumentMouseDown(event: MouseEvent): void {
    const target = event.target as Node;
    if (
      this.pickerOpen() &&
      !this.listbox()?.nativeElement.contains(target) &&
      !this.trigger()?.nativeElement.contains(target)
    ) {
      this.closePicker();
    }
  }

  protected onSearch(value: string): void {
    this.search.set(value);
    this.activeId.set(this.selectableIds()[0] ?? null);
  }

  protected onPickerKey(event: KeyboardEvent): void {
    const ids = this.selectableIds();
    const index = ids.indexOf(this.activeId() ?? -1);
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.activeId.set(ids[Math.min(index + 1, ids.length - 1)] ?? null);
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.activeId.set(ids[Math.max(index - 1, 0)] ?? null);
    } else if (event.key === 'Enter') {
      event.preventDefault();
      const id = this.activeId();
      if (id !== null) {
        this.chooseAccount(id);
      }
    } else if (event.key === 'Escape') {
      // Cierra solo el selector, no el modal.
      event.stopPropagation();
      this.closePicker();
    }
  }

  protected chooseAccount(id: number): void {
    this.accountId.set(id);
    this.accountRejected.set(null);
    this.closePicker();
    this.trigger()?.nativeElement.focus();
  }

  // ---- Confirmar ---------------------------------------------------------

  protected async submit(event: Event): Promise<void> {
    event.preventDefault();
    if (!this.canSubmit()) {
      return;
    }
    this.saving.set(true);
    this.failed.set(false);
    const request = {
      name: this.name().trim(),
      code: this.code().trim() || null,
      accountType: this.accountType()!,
      accountId: this.accountId()!,
    };
    try {
      const original = this.financialAccount();
      const saved = original
        ? await this.api.update(original.id, request)
        : await this.api.create(request);
      this.saved.emit(saved);
    } catch (error) {
      this.showError(error);
    } finally {
      this.saving.set(false);
    }
  }

  private showError(error: unknown): void {
    const problem = asProblem(error);
    const details = problem?.details ?? {};
    switch (problem?.code) {
      case 'DUPLICATE_CODE':
        this.codeDuplicate.set(details['financialAccount'] as Duplicate);
        break;
      case 'INVALID_ACCOUNT':
        this.accountRejected.set(details['reason'] as InvalidAccountReason);
        // El plan cambió desde que se abrió el formulario: se vuelve a pedir.
        void this.loadPlan();
        break;
      case 'TYPE_CHANGE_NOT_ALLOWED':
        this.typeRejected.set(true);
        this.accountType.set(this.financialAccount()?.accountType ?? null);
        break;
      case 'VALIDATION_ERROR': {
        // Los faltantes se marcan en su campo; cualquier otro dato inválido, en el aviso general.
        const fields = (details['fields'] as string[] | undefined) ?? [];
        const known = fields.filter(
          (f): f is Field => f === 'name' || f === 'accountType' || f === 'accountId',
        );
        known.forEach((f) => this.touch(f));
        this.failed.set(known.length < fields.length || fields.length === 0);
        break;
      }
      default:
        this.failed.set(true);
    }
  }
}
