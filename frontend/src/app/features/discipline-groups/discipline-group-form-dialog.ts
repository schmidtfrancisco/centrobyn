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
import { RouterLink } from '@angular/router';
import {
  LucideCalendar,
  LucideCircleX,
  LucideInfo,
  LucideLoaderCircle,
  LucideLock,
  LucidePlus,
  LucideSave,
  LucideTag,
  LucideTriangleAlert,
  LucideUsers,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { AuthService } from '../../core/auth/auth.service';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { FieldError } from '../../shared/field-error/field-error';
import { formatAmount, parseMoney } from '../../shared/format/money';
import { Modal } from '../../shared/modal/modal';
import { Account, AccountsService } from '../accounts/accounts.service';
import {
  InvalidIncomeAccountReason,
  invalidIncomeMessage,
  invalidIncomeReason,
} from '../accounts/income-account';
import { Discipline, DisciplinesService } from '../disciplines/disciplines.service';
import { IncomeAccountSelect } from '../disciplines/income-account-select';
import {
  DisciplineGroup,
  DisciplineGroupListItem,
  DisciplineGroupsService,
  GroupGender,
  UpdateDisciplineGroupRequest,
} from './discipline-groups.service';
import { DisciplineSelect } from './discipline-select';

const AGE_MAX = 120;
/** Lo que entra en la base. */
const CAPACITY_MAX = 32767;

const GENDERS: { value: GroupGender; label: string }[] = [
  { value: 'MIXED', label: 'Mixto' },
  { value: 'FEMALE', label: 'Femenino' },
  { value: 'MALE', label: 'Masculino' },
];

const MONTHS = [
  ['Ene', 'Enero'],
  ['Feb', 'Febrero'],
  ['Mar', 'Marzo'],
  ['Abr', 'Abril'],
  ['May', 'Mayo'],
  ['Jun', 'Junio'],
  ['Jul', 'Julio'],
  ['Ago', 'Agosto'],
  ['Sep', 'Septiembre'],
  ['Oct', 'Octubre'],
  ['Nov', 'Noviembre'],
  ['Dic', 'Diciembre'],
].map(([label, name], index) => ({ value: index + 1, label, name }));

const ALL_MONTHS = MONTHS.map((month) => month.value);

const FAILURES = {
  generic: 'No pudimos guardar el grupo. Probá de nuevo en unos minutos.',
  forbidden: 'Solo la secretaría y el administrador pueden crear o editar grupos.',
  notFound: 'Este grupo ya no existe. Cerrá el formulario y recargá la página.',
};

/** Qué hay que revisar en la configuración del club para poder crear grupos. */
const SETTINGS_PROBLEMS = {
  NOT_SET: 'Falta elegir la categoría de socio pleno en Configuración del club.',
  INACTIVE:
    'La categoría de socio pleno está desactivada. Hay que reactivarla o elegir otra en Configuración del club.',
};

/** Entero escrito a mano. Vacío es `null`, que no es lo mismo que `0`. */
function parseInteger(text: string): number | null | 'invalid' {
  const value = text.trim();
  if (!value) {
    return null;
  }
  return /^-?\d+$/.test(value) ? Number(value) : 'invalid';
}

const toText = (value: number | null) => (value === null ? '' : String(value));

/**
 * Modal «Nuevo grupo» y «Editar grupo» (US-19). Al elegir la disciplina se
 * proponen su cuenta y su precio, que se pueden cambiar. La disciplina, los
 * meses de cobro y el precio se cargan solo en el alta. Lo que pudo cambiar
 * desde que se abrió el formulario lo vuelve a verificar el servidor.
 */
@Component({
  selector: 'app-discipline-group-form-dialog',
  imports: [
    DisciplineIcon,
    DisciplineSelect,
    FieldError,
    IncomeAccountSelect,
    Modal,
    RouterLink,
    LucideCalendar,
    LucideCircleX,
    LucideInfo,
    LucideLoaderCircle,
    LucideLock,
    LucidePlus,
    LucideSave,
    LucideTag,
    LucideTriangleAlert,
    LucideX,
  ],
  templateUrl: './discipline-group-form-dialog.html',
})
export class DisciplineGroupFormDialog implements OnInit {
  private readonly api = inject(DisciplineGroupsService);
  private readonly disciplinesApi = inject(DisciplinesService);
  private readonly accountsApi = inject(AccountsService);
  private readonly auth = inject(AuthService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  /** Grupo a editar; sin él, es un alta. */
  readonly group = input<DisciplineGroupListItem | null>(null);

  readonly saved = output<DisciplineGroup>();
  readonly closed = output<void>();

  protected readonly icon = LucideUsers;
  protected readonly genders = GENDERS;
  protected readonly months = MONTHS;

  // ---- Campos ------------------------------------------------------------

  protected readonly discipline = signal<Discipline | null>(null);
  protected readonly name = signal('');
  protected readonly minAge = signal('');
  protected readonly maxAge = signal('');
  protected readonly gender = signal<GroupGender | null>(null);
  protected readonly capacity = signal('');
  protected readonly incomeAccountId = signal<number | null>(null);
  protected readonly price = signal('');
  protected readonly billingMonths = signal<readonly number[]>(ALL_MONTHS);

  /** Recién cuando la persona pasó por el nombre se marca si falta. */
  protected readonly nameTouched = signal(false);

  // ---- Estado ------------------------------------------------------------

  /** Los datos al día del grupo que se edita. */
  private readonly original = signal<DisciplineGroup | null>(null);
  protected readonly status = signal<'loading' | 'ready' | 'error'>('ready');
  /** Las activas. */
  protected readonly disciplines = signal<Discipline[]>([]);
  protected readonly disciplinesFailed = signal(false);
  protected readonly planAccounts = signal<Account[]>([]);
  protected readonly planStatus = signal<'loading' | 'ready' | 'error'>('loading');

  protected readonly saving = signal(false);
  protected readonly failure = signal<string | null>(null);
  /** Qué falta en la configuración del club; hasta resolverlo no se pueden crear grupos. */
  protected readonly settingsProblem = signal<string | null>(null);
  /** El servidor rechazó la disciplina elegida por estar desactivada. */
  protected readonly disciplineRejected = signal(false);
  /** El nombre que el servidor rechazó por repetido; se limpia al corregirlo. */
  private readonly repeatedName = signal<string | null>(null);
  /** Motivo con el que el servidor rechazó la cuenta elegida. */
  private readonly accountRejected = signal<InvalidIncomeAccountReason | null>(null);

  protected readonly isEdit = computed(() => this.group() !== null);
  /** La configuración del club es solo del administrador. */
  protected readonly canConfigure = computed(() =>
    (this.auth.user()?.roles ?? []).includes('ADMIN'),
  );

  // ---- Validaciones ------------------------------------------------------

  protected readonly nameError = computed(() => {
    const repeated = this.repeatedName();
    if (repeated !== null) {
      return `Ya existe un grupo llamado “${repeated}” en esta disciplina.`;
    }
    return this.nameTouched() && !this.name().trim() ? 'El nombre es obligatorio.' : null;
  });

  private readonly parsedMin = computed(() => parseInteger(this.minAge()));
  private readonly parsedMax = computed(() => parseInteger(this.maxAge()));

  protected readonly ageError = computed(() => {
    const min = this.parsedMin();
    const max = this.parsedMax();
    if (
      [min, max].some((age) => age === 'invalid' || (age !== null && (age < 0 || age > AGE_MAX)))
    ) {
      return `Ingresá una edad entre 0 y ${AGE_MAX}.`;
    }
    return min !== null && max !== null && min > max
      ? 'La edad mínima no puede ser mayor que la máxima.'
      : null;
  });

  private readonly parsedCapacity = computed(() => parseInteger(this.capacity()));

  protected readonly capacityError = computed(() => {
    const capacity = this.parsedCapacity();
    if (capacity === 'invalid') {
      return 'Ingresá un número entero.';
    }
    if (capacity !== null && capacity <= 0) {
      return 'El cupo tiene que ser mayor que cero.';
    }
    return capacity !== null && capacity > CAPACITY_MAX
      ? `El cupo no puede ser mayor que ${formatAmount(CAPACITY_MAX)}.`
      : null;
  });

  /** Aviso, no error: un cupo menor que los inscriptos se puede guardar igual. */
  protected readonly capacityWarning = computed(() => {
    const enrolled = this.original()?.activeEnrollments ?? 0;
    const capacity = this.parsedCapacity();
    if (typeof capacity !== 'number' || this.capacityError() || capacity >= enrolled) {
      return null;
    }
    return `Hay ${enrolled} inscriptos y el cupo es ${capacity}. Los inscriptos actuales no se modifican.`;
  });

  private readonly parsedPrice = computed(() => parseMoney(this.price()));

  protected readonly priceError = computed(() => {
    const price = this.parsedPrice();
    if (price === 'invalid') {
      return 'Ingresá un importe válido, por ejemplo 8.500 o 8.500,50.';
    }
    return price !== null && price < 0 ? 'El precio no puede ser negativo.' : null;
  });

  protected readonly monthsError = computed(() =>
    this.billingMonths().length === 0 ? 'Elegí al menos un mes de cobro.' : null,
  );

  protected readonly disciplineError = computed(() =>
    this.disciplineRejected()
      ? `La disciplina ${this.discipline()?.name} se desactivó. Elegí otra.`
      : null,
  );

  /** La cuenta elegida, con sus datos al día si ya se cargó el plan. */
  protected readonly selectedAccount = computed(() => {
    const id = this.incomeAccountId();
    if (id === null) {
      return null;
    }
    const known = [this.original()?.incomeAccount, this.discipline()?.incomeAccount];
    return this.planAccounts().find((a) => a.id === id) ?? known.find((a) => a?.id === id) ?? null;
  });

  /** Por qué la cuenta elegida no se puede usar; `null` si se puede o no hay. */
  protected readonly accountError = computed(() => {
    const selected = this.selectedAccount();
    const fromPlan = this.planAccounts().find((a) => a.id === selected?.id);
    const reason = this.accountRejected() ?? (fromPlan ? invalidIncomeReason(fromPlan) : null);
    return selected && reason ? invalidIncomeMessage(selected, reason) : null;
  });

  /** Los errores que van arriba del formulario, además del de la configuración. */
  protected readonly alerts = computed(() =>
    [this.failure(), this.disciplineError(), this.accountError()].filter((text) => text !== null),
  );

  // ---- Sugerencias -------------------------------------------------------

  protected readonly accountSuggested = computed(() => {
    const id = this.incomeAccountId();
    return id !== null && id === this.discipline()?.incomeAccount?.id;
  });

  protected readonly priceSuggested = computed(() => {
    const price = this.parsedPrice();
    return price !== null && price === this.discipline()?.suggestedFeeAmount;
  });

  // ---- Lo que se manda ---------------------------------------------------

  /** Los datos que comparten el alta y la edición; `null` si falta algo o hay un dato inválido. */
  private readonly data = computed<UpdateDisciplineGroupRequest | null>(() => {
    const name = this.name().trim();
    const minAge = this.parsedMin();
    const maxAge = this.parsedMax();
    const capacity = this.parsedCapacity();
    if (
      !name ||
      minAge === 'invalid' ||
      maxAge === 'invalid' ||
      capacity === 'invalid' ||
      this.ageError() ||
      this.capacityError()
    ) {
      return null;
    }
    return {
      name,
      minAge,
      maxAge,
      gender: this.gender(),
      capacity,
      incomeAccountId: this.incomeAccountId(),
    };
  });

  private readonly changed = computed(() => {
    const original = this.original();
    const data = this.data();
    return (
      original !== null &&
      data !== null &&
      (data.name !== original.name ||
        data.minAge !== original.minAge ||
        data.maxAge !== original.maxAge ||
        data.gender !== original.gender ||
        data.capacity !== original.capacity ||
        data.incomeAccountId !== (original.incomeAccount?.id ?? null))
    );
  });

  /** Lo que se carga solo en el alta está completo y es válido. */
  private readonly creationReady = computed(
    () =>
      this.discipline() !== null &&
      !this.disciplineRejected() &&
      !this.priceError() &&
      !this.monthsError() &&
      this.settingsProblem() === null,
  );

  protected readonly canSubmit = computed(
    () =>
      !this.saving() &&
      this.data() !== null &&
      this.repeatedName() === null &&
      this.accountError() === null &&
      (this.isEdit() ? this.changed() : this.creationReady()),
  );

  ngOnInit(): void {
    const group = this.group();
    if (group) {
      void this.loadGroup(group.id);
    } else {
      void this.loadDisciplines();
    }
    void this.loadPlan();
  }

  private async loadGroup(id: number): Promise<void> {
    this.status.set('loading');
    try {
      const group = await this.api.get(id);
      this.original.set(group);
      this.name.set(group.name);
      this.minAge.set(toText(group.minAge));
      this.maxAge.set(toText(group.maxAge));
      this.gender.set(group.gender);
      this.capacity.set(toText(group.capacity));
      this.incomeAccountId.set(group.incomeAccount?.id ?? null);
      this.status.set('ready');
    } catch (error) {
      this.status.set('error');
      this.failure.set(
        asProblem(error)?.code === 'GROUP_NOT_FOUND'
          ? FAILURES.notFound
          : 'No pudimos cargar el grupo. Cerrá y volvé a abrir el formulario.',
      );
    }
  }

  private async loadDisciplines(): Promise<void> {
    try {
      this.disciplines.set((await this.disciplinesApi.list()).filter((d) => d.isActive));
      this.disciplinesFailed.set(false);
    } catch {
      this.disciplinesFailed.set(true);
    }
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

  /** Si las disciplinas no se habían podido cargar, se piden de nuevo al abrir el selector. */
  protected onDisciplinesOpened(): void {
    if (this.disciplinesFailed()) {
      void this.loadDisciplines();
    }
  }

  /**
   * Propone la cuenta y el precio de la disciplina elegida. Si no sugiere uno,
   * se saca lo que había propuesto la anterior, pero no lo que cargó la persona.
   */
  protected chooseDiscipline(discipline: Discipline | null): void {
    if (discipline?.incomeAccount || this.accountSuggested()) {
      this.chooseAccount(discipline?.incomeAccount?.id ?? null);
    }
    const fee = discipline?.suggestedFeeAmount ?? null;
    if (fee !== null || this.priceSuggested()) {
      this.price.set(fee === null ? '' : formatAmount(fee));
    }
    this.discipline.set(discipline);
    this.disciplineRejected.set(false);
    // El nombre puede estar libre en la otra disciplina.
    this.repeatedName.set(null);
  }

  protected onName(value: string): void {
    this.name.set(value);
    this.repeatedName.set(null);
  }

  /** Tocar el género elegido lo deja sin definir. */
  protected toggleGender(gender: GroupGender): void {
    this.gender.update((current) => (current === gender ? null : gender));
  }

  protected chooseAccount(id: number | null): void {
    this.incomeAccountId.set(id);
    this.accountRejected.set(null);
  }

  /** Al salir del campo, el importe queda con su punto de miles. */
  protected formatPrice(): void {
    const price = this.parsedPrice();
    if (typeof price === 'number') {
      this.price.set(formatAmount(price));
    }
  }

  protected toggleMonth(month: number): void {
    this.billingMonths.update((months) =>
      ALL_MONTHS.filter((m) => (m === month ? !months.includes(m) : months.includes(m))),
    );
  }

  protected selectAllMonths(): void {
    this.billingMonths.set(ALL_MONTHS);
  }

  protected clearMonths(): void {
    this.billingMonths.set([]);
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
    const data = this.data();
    if (!data || !this.canSubmit()) {
      return;
    }
    this.saving.set(true);
    this.failure.set(null);
    try {
      this.saved.emit(await this.save(data));
    } catch (error) {
      this.showError(error);
      this.revealError();
    } finally {
      this.saving.set(false);
    }
  }

  private save(data: UpdateDisciplineGroupRequest): Promise<DisciplineGroup> {
    const group = this.group();
    return group
      ? this.api.update(group.id, data)
      : this.api.create({
          ...data,
          disciplineId: this.discipline()!.id,
          price: this.parsedPrice() as number | null,
          billingMonths: [...this.billingMonths()],
        });
  }

  private showError(error: unknown): void {
    const problem = asProblem(error);
    const reason = problem?.details?.['reason'];
    switch (problem?.code) {
      case 'DUPLICATE_VALUE':
        this.repeatedName.set(this.name().trim());
        break;
      case 'DISCIPLINE_INACTIVE':
        this.disciplineRejected.set(true);
        // Para que deje de ofrecerse.
        void this.loadDisciplines();
        break;
      case 'INVALID_ACCOUNT':
        this.accountRejected.set(reason as InvalidIncomeAccountReason);
        // El plan cambió desde que se abrió el formulario: se vuelve a pedir.
        void this.loadPlan();
        break;
      case 'FULL_MEMBER_CATEGORY_NOT_CONFIGURED':
        this.settingsProblem.set(SETTINGS_PROBLEMS[reason as keyof typeof SETTINGS_PROBLEMS]);
        break;
      case 'GROUP_NOT_FOUND':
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
