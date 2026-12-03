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
  LucideInfo,
  LucidePencil,
  LucidePlus,
  LucideSave,
  LucideSearch,
  LucideTag,
  LucideTriangleAlert,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { Modal } from '../../shared/modal/modal';
import { Account, AccountsService } from '../accounts/accounts.service';
import { planAccountOptions } from '../financial-accounts/plan-account-options';
import { overlapMessage, overlappingCategories } from './age-range';
import {
  MemberCategoriesService,
  MemberCategory,
  MemberCategoryRequest,
} from './member-categories.service';

/** Por qué la cuenta de ingreso elegida no se puede usar (igual al `reason` de la API). */
export type InvalidIncomeAccountReason = 'INACTIVE' | 'NOT_POSTABLE' | 'NOT_INCOME';

const INVALID_ACCOUNT_MESSAGES: Record<InvalidIncomeAccountReason, string> = {
  INACTIVE: 'Esta cuenta se desactivó. Elegí otra.',
  NOT_POSTABLE: 'Esta cuenta dejó de ser imputable. Elegí otra.',
  NOT_INCOME: 'Esta cuenta dejó de ser de ingreso. Elegí otra.',
};

/** `null` si la cuenta se puede usar como cuenta de ingreso: activa, imputable y de ingreso. */
export function invalidIncomeReason(account: Account): InvalidIncomeAccountReason | null {
  if (!account.isActive) {
    return 'INACTIVE';
  }
  if (!account.isPostable) {
    return 'NOT_POSTABLE';
  }
  if (account.accountType !== 'INCOME') {
    return 'NOT_INCOME';
  }
  return null;
}

const AGE_MIN = 0;
const AGE_MAX = 120;

/** Id de la opción «Sin asignar» en el selector (las cuentas reales empiezan en 1). */
const NONE = 0;

type Field = 'name';
type UniqueField = 'code' | 'name';

/** Dónde se dibuja el desplegable de la cuenta de ingreso (fijo, para que el cuerpo del modal no lo corte). */
interface PickerPosition {
  left: number;
  width: number;
  top: number | null;
  bottom: number | null;
}

/** Edad escrita: vacía es `null`; algo que no es un entero entre 0 y 120 es `'invalid'`. */
function parseAge(raw: string): number | null | 'invalid' {
  const value = raw.trim();
  if (!value) {
    return null;
  }
  if (!/^\d+$/.test(value)) {
    return 'invalid';
  }
  const age = Number(value);
  return age >= AGE_MIN && age <= AGE_MAX ? age : 'invalid';
}

/**
 * Modal «Nueva categoría» y «Editar categoría» (US-12). La cuenta de ingreso
 * es opcional y se elige entre las activas, imputables y de ingreso; el
 * servidor lo vuelve a verificar al confirmar. Un rango que se superpone con
 * otra categoría activa solo se avisa.
 */
@Component({
  selector: 'app-member-category-form-dialog',
  imports: [
    Modal,
    LucideCheck,
    LucideChevronDown,
    LucideCircleX,
    LucideInfo,
    LucidePlus,
    LucideSave,
    LucideSearch,
    LucideTriangleAlert,
    LucideX,
  ],
  templateUrl: './member-category-form-dialog.html',
  host: {
    '(document:mousedown)': 'onDocumentMouseDown($event)',
    '(window:resize)': 'closePicker()',
  },
})
export class MemberCategoryFormDialog implements OnInit {
  private readonly api = inject(MemberCategoriesService);
  private readonly accountsApi = inject(AccountsService);

  /** Categoría a editar; sin ella, es un alta. */
  readonly category = input<MemberCategory | null>(null);
  /** Todas las categorías, para avisar si el rango se superpone con el de otra activa. */
  readonly categories = input<MemberCategory[]>([]);

  readonly saved = output<MemberCategory>();
  readonly closed = output<void>();

  protected readonly icons = { create: LucideTag, edit: LucidePencil };
  protected readonly accountMessages = INVALID_ACCOUNT_MESSAGES;
  protected readonly none = NONE;

  private readonly trigger = viewChild<ElementRef<HTMLElement>>('trigger');
  private readonly listbox = viewChild<ElementRef<HTMLElement>>('listbox');
  private readonly searchInput = viewChild<ElementRef<HTMLInputElement>>('searchInput');

  // ---- Campos ------------------------------------------------------------

  protected readonly code = signal('');
  protected readonly name = signal('');
  protected readonly description = signal('');
  protected readonly minAge = signal('');
  protected readonly maxAge = signal('');
  protected readonly incomeAccountId = signal<number | null>(null);
  protected readonly chargesEnrollment = signal(false);

  /** Campos que la persona ya recorrió: recién ahí se marca si faltan. */
  private readonly touched = signal<ReadonlySet<Field>>(new Set());

  // ---- Estado ------------------------------------------------------------

  protected readonly planAccounts = signal<Account[]>([]);
  protected readonly planStatus = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly saving = signal(false);
  protected readonly failure = signal<'generic' | 'forbidden' | null>(null);
  /** Campos que el servidor rechazó por repetidos; se limpian al editarlos. */
  protected readonly duplicated = signal<ReadonlySet<UniqueField>>(new Set());
  /** Motivo con el que el servidor rechazó la cuenta de ingreso elegida. */
  protected readonly accountRejected = signal<InvalidIncomeAccountReason | null>(null);

  protected readonly isEdit = computed(() => this.category() !== null);

  private readonly parsedMin = computed(() => parseAge(this.minAge()));
  private readonly parsedMax = computed(() => parseAge(this.maxAge()));

  protected readonly minInvalid = computed(() => this.parsedMin() === 'invalid');
  protected readonly maxInvalid = computed(() => this.parsedMax() === 'invalid');

  /** La edad mínima es mayor que la máxima. */
  protected readonly rangeInverted = computed(() => {
    const min = this.parsedMin();
    const max = this.parsedMax();
    return typeof min === 'number' && typeof max === 'number' && min > max;
  });

  protected readonly rangeError = computed(() => {
    if (this.minInvalid() || this.maxInvalid()) {
      return `Ingresá una edad entre ${AGE_MIN} y ${AGE_MAX}.`;
    }
    return this.rangeInverted() ? 'La edad mínima no puede ser mayor que la máxima.' : null;
  });

  /** Aviso, no error: se puede confirmar igual. */
  protected readonly overlapWarning = computed(() => {
    if (this.rangeError()) {
      return null;
    }
    const range = {
      minAge: this.parsedMin() as number | null,
      maxAge: this.parsedMax() as number | null,
    };
    const others = overlappingCategories(range, this.categories(), this.category()?.id ?? null);
    return others.length ? overlapMessage(others) : null;
  });

  /** La cuenta de ingreso elegida, con sus datos al día si ya se cargó el plan. */
  protected readonly selectedAccount = computed(() => {
    const id = this.incomeAccountId();
    if (id === null) {
      return null;
    }
    const fromPlan = this.planAccounts().find((a) => a.id === id);
    if (fromPlan) {
      return { numberCode: fromPlan.numberCode, name: fromPlan.name };
    }
    const own = this.category()?.incomeAccount;
    return own?.id === id ? { numberCode: own.numberCode, name: own.name } : null;
  });

  /** Por qué la cuenta de ingreso elegida no se puede usar; `null` si se puede o no hay. */
  protected readonly accountProblem = computed<InvalidIncomeAccountReason | null>(() => {
    const rejected = this.accountRejected();
    if (rejected) {
      return rejected;
    }
    const account = this.planAccounts().find((a) => a.id === this.incomeAccountId());
    return account ? invalidIncomeReason(account) : null;
  });

  protected showMissing(field: Field): boolean {
    return this.touched().has(field) && !this.name().trim();
  }

  protected isDuplicated(field: UniqueField): boolean {
    return this.duplicated().has(field);
  }

  private readonly request = computed<MemberCategoryRequest>(() => ({
    code: this.code().trim() || null,
    name: this.name().trim(),
    description: this.description().trim() || null,
    minAge: this.parsedMin() as number | null,
    maxAge: this.parsedMax() as number | null,
    incomeAccountId: this.incomeAccountId(),
    chargesEnrollment: this.chargesEnrollment(),
  }));

  private readonly changed = computed(() => {
    const original = this.category();
    if (!original) {
      return true;
    }
    const request = this.request();
    return (
      request.code !== original.code ||
      request.name !== original.name ||
      request.description !== (original.description ?? null) ||
      request.minAge !== original.minAge ||
      request.maxAge !== original.maxAge ||
      request.incomeAccountId !== (original.incomeAccount?.id ?? null) ||
      request.chargesEnrollment !== original.chargesEnrollment
    );
  });

  protected readonly canSubmit = computed(
    () =>
      !this.saving() &&
      this.name().trim() !== '' &&
      this.rangeError() === null &&
      this.duplicated().size === 0 &&
      this.accountProblem() === null &&
      this.changed(),
  );

  // ---- Selector de cuenta de ingreso -------------------------------------

  protected readonly pickerOpen = signal(false);
  protected readonly pickerPosition = signal<PickerPosition | null>(null);
  protected readonly search = signal('');
  protected readonly activeId = signal<number | null>(null);

  protected readonly options = computed(() =>
    planAccountOptions(
      this.planAccounts(),
      this.search(),
      (account) => invalidIncomeReason(account) === null,
    ),
  );

  /** «Sin asignar» se ofrece salvo que la búsqueda no coincida con ella. */
  protected readonly showNone = computed(() => {
    const term = this.search().trim().toLowerCase();
    return !term || 'sin asignar'.includes(term);
  });

  private readonly selectableIds = computed(() => [
    ...(this.showNone() ? [NONE] : []),
    ...this.options()
      .filter((o) => o.selectable)
      .map((o) => o.account.id),
  ]);

  ngOnInit(): void {
    const category = this.category();
    if (category) {
      this.code.set(category.code ?? '');
      this.name.set(category.name);
      this.description.set(category.description ?? '');
      this.minAge.set(category.minAge === null ? '' : String(category.minAge));
      this.maxAge.set(category.maxAge === null ? '' : String(category.maxAge));
      this.incomeAccountId.set(category.incomeAccount?.id ?? null);
      this.chargesEnrollment.set(category.chargesEnrollment);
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

  protected onCode(value: string): void {
    this.code.set(value);
    this.clearDuplicated('code');
  }

  protected onName(value: string): void {
    this.name.set(value);
    this.clearDuplicated('name');
  }

  private clearDuplicated(field: UniqueField): void {
    if (this.duplicated().has(field)) {
      this.duplicated.update((set) => {
        const next = new Set(set);
        next.delete(field);
        return next;
      });
    }
  }

  protected toggleEnrollment(): void {
    this.chargesEnrollment.update((value) => !value);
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
    const down = below >= 320 || below >= rect.top;
    this.pickerPosition.set({
      left: rect.left,
      width: rect.width,
      top: down ? rect.bottom + 4 : null,
      bottom: down ? null : window.innerHeight - rect.top + 4,
    });
    this.search.set('');
    this.activeId.set(this.incomeAccountId() ?? NONE);
    this.pickerOpen.set(true);
    setTimeout(() => this.searchInput()?.nativeElement.focus());
  }

  protected closePicker(): void {
    this.pickerOpen.set(false);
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

  /** `NONE` deja la categoría sin cuenta de ingreso. */
  protected chooseAccount(id: number): void {
    this.incomeAccountId.set(id === NONE ? null : id);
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
    this.failure.set(null);
    try {
      const original = this.category();
      const saved = original
        ? await this.api.update(original.id, this.request())
        : await this.api.create(this.request());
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
      case 'DUPLICATED_VALUE': {
        const fields = (details['fields'] as string[] | undefined) ?? [];
        this.duplicated.set(
          new Set(fields.filter((f): f is UniqueField => f === 'code' || f === 'name')),
        );
        break;
      }
      case 'INVALID_ACCOUNT':
        this.accountRejected.set(details['reason'] as InvalidIncomeAccountReason);
        // El plan cambió desde que se abrió el formulario: se vuelve a pedir.
        void this.loadPlan();
        break;
      case 'VALIDATION_ERROR': {
        // El nombre faltante se marca en su campo; cualquier otro dato inválido, en el aviso general.
        const fields = (details['fields'] as string[] | undefined) ?? [];
        if (fields.includes('name')) {
          this.touch('name');
        }
        if (fields.some((f) => f !== 'name') || fields.length === 0) {
          this.failure.set('generic');
        }
        break;
      }
      case 'FORBIDDEN':
        this.failure.set('forbidden');
        break;
      default:
        this.failure.set('generic');
    }
  }
}
