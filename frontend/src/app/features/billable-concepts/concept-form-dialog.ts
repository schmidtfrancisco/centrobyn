import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import {
  LucideCircleDollarSign,
  LucideCircleX,
  LucideLoaderCircle,
  LucideLock,
  LucidePencil,
  LucidePlus,
  LucideSave,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { FieldError } from '../../shared/field-error/field-error';
import { Modal } from '../../shared/modal/modal';
import { Account, AccountsService } from '../accounts/accounts.service';
import {
  InvalidIncomeAccountReason,
  invalidIncomeMessage,
  invalidIncomeReason,
} from '../accounts/income-account';
import { DisciplineGroupsService } from '../discipline-groups/discipline-groups.service';
import { IncomeAccountSelect } from '../disciplines/income-account-select';
import { MemberCategoriesService } from '../member-categories/member-categories.service';
import {
  BillableConcept,
  BillableConceptsService,
  ChargeType,
  CreateConceptRequest,
  conceptOwner,
} from './billable-concepts.service';
import { OwnerOption, OwnerSelect } from './owner-select';

type LoadStatus = 'loading' | 'ready' | 'error';

/** Un grupo para elegir, con el nombre de su disciplina para los mensajes. */
interface GroupOption extends OwnerOption {
  disciplineName: string;
}

const FAILURES = {
  generic: 'No pudimos guardar el concepto. Probá de nuevo en unos minutos.',
  forbidden: 'Solo la secretaría o un administrador pueden cambiar los conceptos.',
  notFound: 'Este concepto ya no existe. Cerrá el formulario y recargá la página.',
};

/**
 * Modal «Nuevo concepto» y «Editar concepto» (US-79). El tipo define qué se
 * pide: nombre, código y cuenta en un esporádico; grupo o categoría y un
 * agregado en los demás. Al editar, el tipo, el grupo y la categoría no cambian.
 * Se ofrece solo lo activo y el servidor lo vuelve a verificar al confirmar.
 */
@Component({
  selector: 'app-concept-form-dialog',
  imports: [
    FieldError,
    IncomeAccountSelect,
    Modal,
    OwnerSelect,
    LucideCircleX,
    LucideLoaderCircle,
    LucideLock,
    LucidePlus,
    LucideSave,
    LucideX,
  ],
  templateUrl: './concept-form-dialog.html',
})
export class ConceptFormDialog implements OnInit {
  private readonly api = inject(BillableConceptsService);
  private readonly accountsApi = inject(AccountsService);
  private readonly groupsApi = inject(DisciplineGroupsService);
  private readonly categoriesApi = inject(MemberCategoriesService);

  /** Concepto a editar; sin él, es un alta. */
  readonly concept = input<BillableConcept | null>(null);

  readonly saved = output<BillableConcept>();
  readonly closed = output<void>();

  protected readonly icons = { create: LucideCircleDollarSign, edit: LucidePencil };
  protected readonly types: { value: ChargeType; label: string }[] = [
    { value: 'OTHER', label: 'Esporádico' },
    { value: 'ACTIVITY', label: 'De un grupo' },
    { value: 'MEMBERSHIP', label: 'De una categoría' },
  ];

  // ---- Campos ------------------------------------------------------------

  protected readonly type = signal<ChargeType>('OTHER');
  /** Esporádicos. */
  protected readonly name = signal('');
  protected readonly code = signal('');
  protected readonly accountId = signal<number | null>(null);
  /** De un grupo o de una categoría. */
  protected readonly suffix = signal('');
  protected readonly group = signal<GroupOption | null>(null);
  /** La categoría de la tarifa de un grupo, opcional. */
  protected readonly rateCategory = signal<OwnerOption | null>(null);
  /** La categoría de un concepto de cuota societaria. */
  protected readonly category = signal<OwnerOption | null>(null);

  /** Recién cuando la persona pasó por un campo se marca si falta. */
  protected readonly nameTouched = signal(false);
  protected readonly codeTouched = signal(false);
  protected readonly suffixTouched = signal(false);

  // ---- Opciones ----------------------------------------------------------

  protected readonly accounts = signal<Account[]>([]);
  protected readonly accountsStatus = signal<LoadStatus>('loading');
  protected readonly groups = signal<GroupOption[]>([]);
  protected readonly groupsStatus = signal<LoadStatus>('loading');
  protected readonly categories = signal<OwnerOption[]>([]);
  protected readonly categoriesStatus = signal<LoadStatus>('loading');

  // ---- Estado ------------------------------------------------------------

  protected readonly saving = signal(false);
  protected readonly failure = signal<string | null>(null);
  /** Nombre del concepto que ya tiene el código cargado; se limpia al editarlo. */
  private readonly codeOwner = signal<string | null>(null);
  private readonly suffixRepeated = signal(false);
  /** El grupo ya tiene una tarifa activa para la categoría elegida. */
  private readonly rateRepeated = signal(false);
  /** Lo elegido se desactivó mientras tanto; se limpia al elegir otro. */
  protected readonly groupInactive = signal<'GROUP' | 'DISCIPLINE' | null>(null);
  protected readonly categoryInactive = signal(false);
  private readonly accountRejected = signal<InvalidIncomeAccountReason | null>(null);

  protected readonly isEdit = computed(() => this.concept() !== null);

  /** El por defecto es el único que puede no tener agregado. */
  protected readonly suffixOptional = computed(() => this.concept()?.isDefault ?? false);

  protected readonly nameError = computed(() =>
    this.nameTouched() && !this.name().trim() ? 'El nombre es obligatorio.' : null,
  );

  protected readonly codeError = computed(() => {
    if (this.codeOwner() !== null) {
      return `Ya existe un concepto con este código: ${this.codeOwner()}.`;
    }
    return this.codeTouched() && !this.code().trim() ? 'El código es obligatorio.' : null;
  });

  protected readonly suffixError = computed(() => {
    if (this.suffixRepeated()) {
      const owner = this.type() === 'ACTIVITY' ? 'este grupo' : 'esta categoría';
      return `Ya existe un concepto activo con este agregado en ${owner}.`;
    }
    return this.suffixTouched() && !this.suffixOptional() && !this.suffix().trim()
      ? 'El agregado es obligatorio.'
      : null;
  });

  protected readonly rateError = computed(() =>
    this.rateRepeated()
      ? `Este grupo ya tiene una tarifa activa para ${this.rateCategory()?.label}.`
      : null,
  );

  /** `Vóley · Sub-14` o `Cadete`; `null` mientras no se elija. */
  protected readonly owner = computed(() => {
    const concept = this.concept();
    if (concept) {
      return conceptOwner(concept);
    }
    return (this.type() === 'ACTIVITY' ? this.group() : this.category())?.label ?? null;
  });

  /** El nombre completo con el que va a quedar; `null` mientras falte algo. */
  protected readonly preview = computed(() => {
    const owner = this.owner();
    const suffix = this.suffix().trim();
    if (!owner || (!suffix && !this.suffixOptional())) {
      return null;
    }
    return suffix ? `${owner} — ${suffix}` : owner;
  });

  /** La cuenta elegida, con sus datos al día si ya se cargó el plan. */
  protected readonly selectedAccount = computed(() => {
    const id = this.accountId();
    if (id === null) {
      return null;
    }
    const own = this.concept()?.account ?? null;
    return this.accounts().find((a) => a.id === id) ?? (own?.id === id ? own : null);
  });

  /** Por qué la cuenta elegida no se puede usar; `null` si se puede o no hay. */
  protected readonly accountError = computed(() => {
    const selected = this.selectedAccount();
    const fromPlan = this.accounts().find((a) => a.id === selected?.id);
    const reason = this.accountRejected() ?? (fromPlan ? invalidIncomeReason(fromPlan) : null);
    return selected && reason ? invalidIncomeMessage(selected, reason) : null;
  });

  /** El aviso de arriba del formulario: una falla o algo elegido que dejó de servir. */
  protected readonly banner = computed(() => {
    if (this.failure()) {
      return this.failure();
    }
    if (this.type() === 'OTHER') {
      return this.accountError();
    }
    if (this.groupInactive() === 'GROUP') {
      return `El grupo ${this.group()?.label} se desactivó. Elegí otro.`;
    }
    if (this.groupInactive() === 'DISCIPLINE') {
      return `La disciplina ${this.group()?.disciplineName} se desactivó. Elegí un grupo de otra disciplina.`;
    }
    if (this.categoryInactive()) {
      const category = this.type() === 'ACTIVITY' ? this.rateCategory() : this.category();
      return `La categoría ${category?.label} se desactivó. Elegí otra.`;
    }
    return null;
  });

  /** Lo que se va a mandar; `null` mientras falte algo. */
  private readonly request = computed<CreateConceptRequest | null>(() => {
    const empty: CreateConceptRequest = {
      chargeType: this.type(),
      name: null,
      code: null,
      incomeAccountId: null,
      disciplineGroupId: null,
      memberCategoryId: null,
    };
    if (this.type() === 'OTHER') {
      const name = this.name().trim();
      const code = this.code().trim();
      return name && code ? { ...empty, name, code, incomeAccountId: this.accountId() } : null;
    }
    if (!this.preview()) {
      return null;
    }
    const name = this.suffix().trim() || null;
    return this.type() === 'ACTIVITY'
      ? {
          ...empty,
          name,
          disciplineGroupId: this.group()?.id ?? null,
          memberCategoryId: this.rateCategory()?.id ?? null,
        }
      : { ...empty, name, memberCategoryId: this.category()?.id ?? null };
  });

  private readonly changed = computed(() => {
    const original = this.concept();
    const request = this.request();
    if (!original || !request) {
      return true;
    }
    return (
      request.name !== original.name ||
      (original.chargeType === 'OTHER' &&
        (request.code !== original.code ||
          request.incomeAccountId !== (original.account?.id ?? null)))
    );
  });

  protected readonly canSubmit = computed(() => {
    if (this.saving() || !this.request() || !this.changed()) {
      return false;
    }
    return this.type() === 'OTHER'
      ? this.codeOwner() === null && this.accountError() === null
      : !this.suffixRepeated() &&
          !this.rateRepeated() &&
          this.groupInactive() === null &&
          !this.categoryInactive();
  });

  ngOnInit(): void {
    const concept = this.concept();
    if (concept) {
      this.type.set(concept.chargeType);
      if (concept.chargeType === 'OTHER') {
        this.name.set(concept.name ?? '');
        this.code.set(concept.code ?? '');
        this.accountId.set(concept.account?.id ?? null);
      } else {
        this.suffix.set(concept.name ?? '');
      }
    }
    // Al editar uno de un grupo o una categoría no hay nada para elegir.
    if (!concept || concept.chargeType === 'OTHER') {
      void this.loadAccounts();
    }
    if (!concept) {
      void this.loadGroups();
      void this.loadCategories();
    }
  }

  private async loadAccounts(): Promise<void> {
    try {
      this.accounts.set(await this.accountsApi.list());
      this.accountsStatus.set('ready');
    } catch {
      this.accountsStatus.set('error');
    }
  }

  /** Solo los grupos activos de disciplinas activas. */
  private async loadGroups(): Promise<void> {
    try {
      const groups = await this.groupsApi.list({
        search: '',
        disciplineId: null,
        gender: null,
        withCapacity: false,
        includeInactive: false,
      });
      this.groups.set(
        groups.map(({ id, name, discipline }) => ({
          id,
          label: `${discipline.name} · ${name}`,
          icon: discipline.icon,
          colorHex: discipline.colorHex,
          disciplineName: discipline.name,
        })),
      );
      this.groupsStatus.set('ready');
    } catch {
      this.groupsStatus.set('error');
    }
  }

  private async loadCategories(): Promise<void> {
    try {
      const categories = await this.categoriesApi.list();
      this.categories.set(
        categories.filter((c) => c.isActive).map(({ id, name }) => ({ id, label: name })),
      );
      this.categoriesStatus.set('ready');
    } catch {
      this.categoriesStatus.set('error');
    }
  }

  // ---- Edición de campos -------------------------------------------------

  /** Lo cargado se conserva; los rechazos eran del tipo que se deja. */
  protected chooseType(type: ChargeType): void {
    if (type === this.type()) {
      return;
    }
    this.type.set(type);
    this.suffixTouched.set(false);
    this.failure.set(null);
    this.suffixRepeated.set(false);
    this.rateRepeated.set(false);
    this.groupInactive.set(null);
    this.categoryInactive.set(false);
  }

  protected onCode(value: string): void {
    this.code.set(value);
    this.codeOwner.set(null);
  }

  protected onSuffix(value: string): void {
    this.suffix.set(value);
    this.suffixRepeated.set(false);
  }

  protected chooseAccount(id: number | null): void {
    this.accountId.set(id);
    this.accountRejected.set(null);
  }

  protected chooseGroup(option: OwnerOption | null): void {
    this.group.set(this.groups().find((group) => group.id === option?.id) ?? null);
    this.groupInactive.set(null);
    this.suffixRepeated.set(false);
    this.rateRepeated.set(false);
  }

  protected chooseRateCategory(option: OwnerOption | null): void {
    this.rateCategory.set(option);
    this.rateRepeated.set(false);
    this.categoryInactive.set(false);
  }

  protected chooseCategory(option: OwnerOption | null): void {
    this.category.set(option);
    this.suffixRepeated.set(false);
    this.categoryInactive.set(false);
  }

  // ---- Confirmar ---------------------------------------------------------

  /** Mientras se guarda no se puede cerrar: no se sabría si quedó guardado. */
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
      const original = this.concept();
      const { name, code, incomeAccountId } = request;
      const saved = original
        ? await this.api.update(original.id, { name, code, incomeAccountId })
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
      case 'DUPLICATE_VALUE':
        if ((details['fields'] as string[]).includes('code')) {
          this.codeOwner.set((details['concept'] as { fullName: string }).fullName);
        } else {
          this.suffixRepeated.set(true);
        }
        break;
      case 'DUPLICATE_CATEGORY_RATE':
        this.rateRepeated.set(true);
        break;
      // Lo que se ofrecía cambió desde que se abrió el formulario: se vuelve a pedir.
      case 'INVALID_ACCOUNT':
        this.accountRejected.set(details['reason'] as InvalidIncomeAccountReason);
        void this.loadAccounts();
        break;
      case 'GROUP_INACTIVE':
        this.groupInactive.set(details['reason'] as 'GROUP' | 'DISCIPLINE');
        void this.loadGroups();
        break;
      case 'CATEGORY_INACTIVE':
        this.categoryInactive.set(true);
        void this.loadCategories();
        break;
      case 'CONCEPT_NOT_FOUND':
        this.failure.set(FAILURES.notFound);
        break;
      case 'FORBIDDEN':
        this.failure.set(FAILURES.forbidden);
        break;
      default:
        this.failure.set(FAILURES.generic);
    }
  }
}
