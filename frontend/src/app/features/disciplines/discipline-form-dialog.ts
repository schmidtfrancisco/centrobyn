import {
  Component,
  ElementRef,
  Injector,
  OnInit,
  afterNextRender,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import {
  LucideCircleX,
  LucideInfo,
  LucideLoaderCircle,
  LucidePencil,
  LucidePlus,
  LucideSave,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { FieldError } from '../../shared/field-error/field-error';
import { formatAmount, parseMoney } from '../../shared/format/money';
import { Modal } from '../../shared/modal/modal';
import { Account, AccountsService } from '../accounts/accounts.service';
import { InvalidIncomeAccountReason, invalidIncomeReason } from '../accounts/income-account';
import { ColorField } from './color-field';
import { Discipline, DisciplineRequest, DisciplinesService } from './disciplines.service';
import { IconField } from './icon-field';
import { IncomeAccountSelect } from './income-account-select';

/** Qué le pasó a la cuenta elegida, para completar «ya no se puede usar: …». */
const INVALID_ACCOUNT_REASONS: Record<InvalidIncomeAccountReason, string> = {
  INACTIVE: 'se desactivó',
  NOT_POSTABLE: 'dejó de aceptar imputaciones',
  NOT_INCOME: 'dejó de ser una cuenta de ingresos',
};

const FAILURES = {
  generic: 'No pudimos guardar la disciplina. Probá de nuevo en unos minutos.',
  forbidden: 'Solo un administrador puede crear o editar disciplinas.',
  notFound: 'Esta disciplina ya no existe. Cerrá el formulario y recargá la página.',
};

/**
 * Modal «Nueva disciplina» y «Editar disciplina» (US-17). El precio y la
 * cuenta son sugerencias para los grupos nuevos: vacío es «no hay sugerencia»
 * y cero es «sin arancel». La cuenta se filtra acá y el servidor la vuelve a
 * verificar al confirmar.
 */
@Component({
  selector: 'app-discipline-form-dialog',
  imports: [
    ColorField,
    DisciplineIcon,
    FieldError,
    IconField,
    IncomeAccountSelect,
    Modal,
    LucideCircleX,
    LucideInfo,
    LucideLoaderCircle,
    LucidePlus,
    LucideSave,
    LucideX,
  ],
  templateUrl: './discipline-form-dialog.html',
})
export class DisciplineFormDialog implements OnInit {
  private readonly api = inject(DisciplinesService);
  private readonly accountsApi = inject(AccountsService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  /** Disciplina a editar; sin ella, es un alta. */
  readonly discipline = input<Discipline | null>(null);

  readonly saved = output<Discipline>();
  readonly closed = output<void>();

  protected readonly icons = { create: LucidePlus, edit: LucidePencil };

  // ---- Campos ------------------------------------------------------------

  protected readonly code = signal('');
  protected readonly name = signal('');
  protected readonly description = signal('');
  protected readonly icon = signal<string | null>(null);
  protected readonly color = signal<string | null>(null);
  protected readonly fee = signal('');
  protected readonly incomeAccountId = signal<number | null>(null);

  /** Recién cuando la persona pasó por el nombre se marca si falta. */
  protected readonly nameTouched = signal(false);

  // ---- Estado ------------------------------------------------------------

  protected readonly planAccounts = signal<Account[]>([]);
  protected readonly planStatus = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly saving = signal(false);
  protected readonly failure = signal<string | null>(null);
  /** Nombre de la disciplina que ya tiene el código cargado; se limpia al editarlo. */
  protected readonly codeOwner = signal<string | null>(null);
  /** El servidor rechazó el nombre por repetido; se limpia al editarlo. */
  protected readonly nameRepeated = signal(false);
  /** Motivo con el que el servidor rechazó la cuenta elegida. */
  private readonly accountRejected = signal<InvalidIncomeAccountReason | null>(null);

  protected readonly isEdit = computed(() => this.discipline() !== null);

  protected readonly nameError = computed(() => {
    if (this.nameRepeated()) {
      return 'Ya existe una disciplina con ese nombre.';
    }
    return this.nameTouched() && !this.name().trim() ? 'El nombre es obligatorio.' : null;
  });

  private readonly parsedFee = computed(() => parseMoney(this.fee()));

  protected readonly feeError = computed(() => {
    const fee = this.parsedFee();
    if (fee === 'invalid') {
      return 'Ingresá un importe válido, por ejemplo 8.500 o 8.500,50.';
    }
    return fee !== null && fee < 0 ? 'El precio no puede ser negativo.' : null;
  });

  /** La cuenta elegida, con sus datos al día si ya se cargó el plan. */
  protected readonly selectedAccount = computed(() => {
    const id = this.incomeAccountId();
    if (id === null) {
      return null;
    }
    const own = this.discipline()?.incomeAccount ?? null;
    return this.planAccounts().find((a) => a.id === id) ?? (own?.id === id ? own : null);
  });

  /** Por qué la cuenta elegida no se puede usar; `null` si se puede o no hay. */
  protected readonly accountError = computed(() => {
    const selected = this.selectedAccount();
    const fromPlan = this.planAccounts().find((a) => a.id === selected?.id);
    const reason = this.accountRejected() ?? (fromPlan ? invalidIncomeReason(fromPlan) : null);
    return selected && reason
      ? `La cuenta ${selected.numberCode} ${selected.name} ya no se puede usar: ${INVALID_ACCOUNT_REASONS[reason]}. Elegí otra.`
      : null;
  });

  /** Lo que se va a mandar; `null` mientras falte algo o haya un dato inválido. */
  private readonly request = computed<DisciplineRequest | null>(() => {
    const name = this.name().trim();
    const icon = this.icon();
    const colorHex = this.color();
    const fee = this.parsedFee();
    if (!name || !icon || !colorHex || fee === 'invalid' || this.feeError()) {
      return null;
    }
    return {
      code: this.code().trim() || null,
      name,
      description: this.description().trim() || null,
      icon,
      colorHex,
      suggestedFeeAmount: fee,
      incomeAccountId: this.incomeAccountId(),
    };
  });

  private readonly changed = computed(() => {
    const original = this.discipline();
    const request = this.request();
    return (
      !original ||
      !request ||
      request.code !== original.code ||
      request.name !== original.name ||
      request.description !== original.description ||
      request.icon !== original.icon ||
      request.colorHex !== original.colorHex.toUpperCase() ||
      request.suggestedFeeAmount !== original.suggestedFeeAmount ||
      request.incomeAccountId !== (original.incomeAccount?.id ?? null)
    );
  });

  /** Al cambiar una sugerencia de una disciplina con grupos: qué pasa con ellos. */
  protected readonly groupsNotice = computed(() => {
    const original = this.discipline();
    if (!original || original.groupsCount === 0 || this.feeError()) {
      return null;
    }
    if (
      this.parsedFee() === original.suggestedFeeAmount &&
      this.incomeAccountId() === (original.incomeAccount?.id ?? null)
    ) {
      return null;
    }
    const groups =
      original.groupsCount === 1
        ? `El grupo de ${original.name} conserva el precio y la cuenta que tiene.`
        : `Los ${original.groupsCount} grupos de ${original.name} conservan el precio y la cuenta que tienen.`;
    return `${groups} Lo nuevo se usa en los grupos que crees desde ahora.`;
  });

  protected readonly canSubmit = computed(
    () =>
      !this.saving() &&
      this.request() !== null &&
      this.codeOwner() === null &&
      !this.nameRepeated() &&
      this.accountError() === null &&
      this.changed(),
  );

  ngOnInit(): void {
    const discipline = this.discipline();
    if (discipline) {
      this.code.set(discipline.code ?? '');
      this.name.set(discipline.name);
      this.description.set(discipline.description ?? '');
      this.icon.set(discipline.icon);
      this.color.set(discipline.colorHex.toUpperCase());
      this.fee.set(
        discipline.suggestedFeeAmount === null ? '' : formatAmount(discipline.suggestedFeeAmount),
      );
      this.incomeAccountId.set(discipline.incomeAccount?.id ?? null);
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

  protected onCode(value: string): void {
    this.code.set(value);
    this.codeOwner.set(null);
  }

  protected onName(value: string): void {
    this.name.set(value);
    this.nameRepeated.set(false);
  }

  /** Al salir del campo, el importe queda con su punto de miles. */
  protected formatFee(): void {
    const fee = this.parsedFee();
    if (typeof fee === 'number') {
      this.fee.set(formatAmount(fee));
    }
  }

  protected chooseAccount(id: number | null): void {
    this.incomeAccountId.set(id);
    this.accountRejected.set(null);
  }

  // ---- Confirmar ---------------------------------------------------------

  /** Mientras se guarda no se puede cerrar: no se sabría si quedó guardada. */
  protected close(): void {
    if (!this.saving()) {
      this.closed.emit();
    }
  }

  protected async submit(event: Event): Promise<void> {
    event.preventDefault();
    const request = this.request();
    if (!request || !this.canSubmit()) {
      return;
    }
    this.saving.set(true);
    this.failure.set(null);
    try {
      const original = this.discipline();
      const saved = original
        ? await this.api.update(original.id, request)
        : await this.api.create(request);
      this.saved.emit(saved);
    } catch (error) {
      this.showError(error);
      this.revealError();
    } finally {
      this.saving.set(false);
    }
  }

  private showError(error: unknown): void {
    const problem = asProblem(error);
    const details = problem?.details ?? {};
    switch (problem?.code) {
      case 'DUPLICATE_VALUE': {
        const fields = details['fields'] as string[];
        // Si los dos están repetidos, la disciplina informada es la que tiene el código.
        if (fields.includes('code')) {
          this.codeOwner.set((details['discipline'] as { name: string }).name);
        }
        this.nameRepeated.set(fields.includes('name'));
        break;
      }
      case 'INVALID_ACCOUNT':
        this.accountRejected.set(details['reason'] as InvalidIncomeAccountReason);
        // El plan cambió desde que se abrió el formulario: se vuelve a pedir.
        void this.loadPlan();
        break;
      case 'DISCIPLINE_NOT_FOUND':
        this.failure.set(FAILURES.notFound);
        break;
      case 'FORBIDDEN':
        this.failure.set(FAILURES.forbidden);
        break;
      default:
        this.failure.set(FAILURES.generic);
    }
  }

  /** El formulario es largo: el primer error tiene que quedar a la vista. */
  private revealError(): void {
    afterNextRender(
      () =>
        this.host.nativeElement
          .querySelector('[role="alert"], [aria-invalid="true"]')
          ?.scrollIntoView?.({ block: 'center' }),
      { injector: this.injector },
    );
  }
}
