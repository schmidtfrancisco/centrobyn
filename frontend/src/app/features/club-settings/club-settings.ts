import { Component, OnInit, computed, inject, signal } from '@angular/core';
import {
  LucideCircleCheck,
  LucideClock,
  LucideLoaderCircle,
  LucideLock,
  LucideRotateCcw,
  LucideSave,
  LucideSettings,
  LucideShieldX,
  LucideTriangleAlert,
  LucideX,
  LucideCircleX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { FieldError } from '../../shared/field-error/field-error';
import { Modal } from '../../shared/modal/modal';
import { formatMoney } from '../../shared/format/money';
import { formatReceiptNumber } from '../../shared/format/receipt';
import {
  MemberCategoriesService,
  MemberCategory,
} from '../member-categories/member-categories.service';
import {
  ClubSettings,
  ClubSettingsRequest,
  ClubSettingsService,
  OtherConcept,
  ReceiptBookKey,
} from './club-settings.service';
import { OptionSelect, SelectOption } from './option-select';

export const GRACE_MIN = 0;
export const GRACE_MAX = 90;
export const DUE_DAY_MIN = 1;
export const DUE_DAY_MAX = 28;

const RECEIPT_BOOKS: { key: ReceiptBookKey; label: string; code: string }[] = [
  { key: 'desk', label: 'Secretaría', code: 'DESK' },
  { key: 'collector', label: 'Cobradores', code: 'COLLECTOR' },
  { key: 'income', label: 'Ingresos varios', code: 'INCOME' },
];

/** Campos de la pantalla, con el nombre que les da la API en `details.fields`. */
type Field =
  | 'clubName'
  | 'gracePeriodDays'
  | 'paymentDueDay'
  | 'morosityProlongedDays'
  | 'fullMemberCategoryId'
  | 'enrollmentConceptId'
  | 'receiptBooks.desk.firstNumber'
  | 'receiptBooks.collector.firstNumber'
  | 'receiptBooks.income.firstNumber';

/** Mensaje de cada campo que la API rechazó por inválido sin que la pantalla lo viera. */
const SERVER_FIELD_MESSAGES: Record<Field, string> = {
  clubName: 'Ingresá el nombre del club (hasta 120 caracteres).',
  gracePeriodDays: `Tiene que ser un número entre ${GRACE_MIN} y ${GRACE_MAX}.`,
  paymentDueDay: `Tiene que ser un día entre ${DUE_DAY_MIN} y ${DUE_DAY_MAX}.`,
  morosityProlongedDays: 'Tiene que ser mayor que la tolerancia.',
  fullMemberCategoryId: 'Elegí una categoría de la lista.',
  enrollmentConceptId: 'Elegí un concepto de la lista.',
  'receiptBooks.desk.firstNumber': 'Tiene que ser un número mayor que cero.',
  'receiptBooks.collector.firstNumber': 'Tiene que ser un número mayor que cero.',
  'receiptBooks.income.firstNumber': 'Tiene que ser un número mayor que cero.',
};

/** Número entero sin signo escrito en un campo de texto; `null` si no lo es. */
function parseCount(value: string): number | null {
  const trimmed = value.trim();
  return /^\d{1,9}$/.test(trimmed) ? Number(trimmed) : null;
}

/**
 * Configuración general del club (US-99): nombre, plazos de cobranza, valores
 * por defecto y talonario de recibos. Una sola fila, que solo se edita. Avisa
 * lo que falta configurar o se desactivó, y antes de cambiar la tolerancia
 * advierte que cambia el estado de los socios con deuda.
 */
@Component({
  selector: 'app-club-settings',
  imports: [
    FieldError,
    Modal,
    OptionSelect,
    LucideCircleCheck,
    LucideCircleX,
    LucideLoaderCircle,
    LucideLock,
    LucideRotateCcw,
    LucideSave,
    LucideSettings,
    LucideShieldX,
    LucideTriangleAlert,
    LucideX,
  ],
  templateUrl: './club-settings.html',
  host: { class: 'flex flex-1 flex-col gap-6 short:gap-4' },
})
export class ClubSettingsPage implements OnInit {
  private readonly api = inject(ClubSettingsService);
  private readonly categoriesApi = inject(MemberCategoriesService);

  protected readonly receiptBooks = RECEIPT_BOOKS;
  protected readonly toleranceIcon = LucideClock;
  protected readonly formatReceiptNumber = formatReceiptNumber;

  protected readonly status = signal<'loading' | 'ready' | 'error' | 'forbidden'>('loading');
  /** Lo que está guardado: los avisos y el bloqueo se calculan con esto. */
  protected readonly saved = signal<ClubSettings | null>(null);
  private readonly categories = signal<MemberCategory[]>([]);
  private readonly concepts = signal<OtherConcept[]>([]);

  // ---- Formulario ------------------------------------------------------------

  protected readonly clubName = signal('');
  protected readonly grace = signal('');
  protected readonly dueDay = signal('');
  protected readonly morosity = signal('');
  protected readonly categoryId = signal<number | null>(null);
  protected readonly conceptId = signal<number | null>(null);
  protected readonly firstNumbers = {
    desk: signal(''),
    collector: signal(''),
    income: signal(''),
  } satisfies Record<ReceiptBookKey, unknown>;

  // ---- Guardar ---------------------------------------------------------------

  protected readonly confirmingTolerance = signal(false);
  protected readonly saving = signal(false);
  protected readonly justSaved = signal(false);
  /** Lo que rechazó el servidor, por campo; se borra al editar el campo. */
  protected readonly serverErrors = signal<Partial<Record<Field, string>>>({});
  protected readonly saveError = signal<string | null>(null);

  // ---- Derivados -------------------------------------------------------------

  protected readonly categoryOptions = computed<SelectOption[]>(() =>
    this.categories()
      .filter((c) => c.isActive)
      .map((c) => ({ id: c.id, label: c.name })),
  );

  protected readonly conceptOptions = computed<SelectOption[]>(() =>
    this.concepts()
      .filter((c) => c.isActive)
      .map((c) => ({
        id: c.id,
        label: c.name,
        detail: c.currentPrice === null ? 'Sin precio' : formatMoney(Number(c.currentPrice)),
      })),
  );

  /** Con grupos creados, la categoría configurada no se puede cambiar. */
  protected readonly categoryLocked = computed(() => {
    const saved = this.saved();
    return saved !== null && saved.hasGroups && saved.fullMemberCategory !== null;
  });

  /** Avisos de configuración incompleta o desactivada, según lo guardado. */
  protected readonly warnings = computed(() => {
    const saved = this.saved();
    if (!saved) {
      return [];
    }
    const warnings: string[] = [];
    const category = saved.fullMemberCategory;
    if (!category) {
      warnings.push(
        'Falta elegir la categoría de socio pleno. Hasta que la elijas, no se van a poder crear grupos.',
      );
    } else if (!category.isActive) {
      warnings.push(
        this.categoryLocked()
          ? `La categoría de socio pleno «${category.name}» está desactivada en Categorías. Como ya hay grupos, no se puede cambiar: reactivala en Categorías.`
          : `La categoría de socio pleno «${category.name}» está desactivada en Categorías. Elegí otra o reactivala.`,
      );
    }
    const concept = saved.enrollmentConcept;
    if (!concept) {
      warnings.push(
        'Falta elegir el concepto de inscripción. Hasta que lo elijas, no se van a poder dar de alta socios que cobran inscripción.',
      );
    } else if (!concept.isActive) {
      warnings.push(
        `El concepto de inscripción «${concept.name}» está desactivado en Conceptos y precios. Elegí otro o reactivalo.`,
      );
    } else if (!concept.hasIncomeAccount || concept.currentPrice === null) {
      const missing = !concept.hasIncomeAccount
        ? concept.currentPrice === null
          ? 'no tiene cuenta de ingreso ni precio vigente'
          : 'no tiene cuenta de ingreso'
        : 'no tiene precio vigente';
      warnings.push(
        `El concepto de inscripción «${concept.name}» ${missing}. Hasta que se lo cargues en Conceptos y precios, no se van a poder dar de alta socios que cobran inscripción.`,
      );
    }
    return warnings;
  });

  private readonly graceValue = computed(() => {
    const value = parseCount(this.grace());
    return value !== null && value >= GRACE_MIN && value <= GRACE_MAX ? value : null;
  });

  /** Errores que se ven mientras se escribe. El nombre vacío solo deshabilita guardar. */
  protected readonly errors = computed<Partial<Record<Field, string>>>(() => {
    const errors: Partial<Record<Field, string>> = {};
    if (this.graceValue() === null) {
      errors.gracePeriodDays = SERVER_FIELD_MESSAGES.gracePeriodDays;
    }
    const dueDay = parseCount(this.dueDay());
    if (dueDay === null || dueDay < DUE_DAY_MIN || dueDay > DUE_DAY_MAX) {
      errors.paymentDueDay = SERVER_FIELD_MESSAGES.paymentDueDay;
    }
    const morosity = parseCount(this.morosity());
    const grace = this.graceValue();
    if (morosity === null) {
      errors.morosityProlongedDays = 'Tiene que ser un número de días.';
    } else if (grace !== null && morosity <= grace) {
      errors.morosityProlongedDays = `Tiene que ser mayor que la tolerancia (${grace} días).`;
    }
    for (const book of RECEIPT_BOOKS) {
      if (this.bookEditable(book.key)) {
        const first = parseCount(this.firstNumbers[book.key]());
        if (first === null || first < 1) {
          errors[`receiptBooks.${book.key}.firstNumber`] =
            'Tiene que ser un número mayor que cero.';
        }
      }
    }
    return { ...errors, ...this.serverErrors() };
  });

  protected readonly dirty = computed(() => {
    const saved = this.saved();
    if (!saved) {
      return false;
    }
    return (
      this.clubName() !== saved.clubName ||
      this.grace() !== String(saved.gracePeriodDays) ||
      this.dueDay() !== String(saved.paymentDueDay) ||
      this.morosity() !== String(saved.morosityProlongedDays) ||
      this.categoryId() !== (saved.fullMemberCategory?.id ?? null) ||
      this.conceptId() !== (saved.enrollmentConcept?.id ?? null) ||
      RECEIPT_BOOKS.some(
        (book) =>
          this.bookEditable(book.key) &&
          this.firstNumbers[book.key]() !== String(saved.receiptBooks[book.key].nextNumber),
      )
    );
  });

  protected readonly canSave = computed(
    () =>
      this.dirty() &&
      !this.saving() &&
      this.clubName().trim() !== '' &&
      Object.keys(this.errors()).length === 0,
  );

  ngOnInit(): void {
    void this.load();
  }

  protected async load(): Promise<void> {
    this.status.set('loading');
    try {
      const [settings, categories, concepts] = await Promise.all([
        this.api.get(),
        this.categoriesApi.list(),
        this.api.otherConcepts(),
      ]);
      this.categories.set(categories);
      this.concepts.set(concepts);
      this.reset(settings);
      this.status.set('ready');
    } catch (error) {
      this.status.set(asProblem(error)?.code === 'FORBIDDEN' ? 'forbidden' : 'error');
    }
  }

  // ---- Edición ---------------------------------------------------------------

  protected bookEditable(key: ReceiptBookKey): boolean {
    return this.saved()?.receiptBooks[key].locked === false;
  }

  /** Después de editar un campo: se borra lo que había rechazado el servidor para ese campo. */
  protected edited(field: Field): void {
    this.justSaved.set(false);
    this.saveError.set(null);
    if (this.serverErrors()[field]) {
      const { [field]: _, ...rest } = this.serverErrors();
      this.serverErrors.set(rest);
    }
  }

  protected bookField(key: ReceiptBookKey): Field {
    return `receiptBooks.${key}.firstNumber`;
  }

  /** Ayuda del talonario editable: cómo va a salir el primer recibo. */
  protected firstReceiptHelp(key: ReceiptBookKey): string {
    const first = parseCount(this.firstNumbers[key]());
    const prefix =
      first !== null && first >= 1
        ? `El primer recibo va a ser el N° ${formatReceiptNumber(first)}. `
        : '';
    return `${prefix}Después del primer recibo de este talonario ya no se puede cambiar.`;
  }

  protected discard(): void {
    const saved = this.saved();
    if (saved) {
      this.reset(saved);
    }
  }

  private reset(settings: ClubSettings): void {
    this.saved.set(settings);
    this.clubName.set(settings.clubName);
    this.grace.set(String(settings.gracePeriodDays));
    this.dueDay.set(String(settings.paymentDueDay));
    this.morosity.set(String(settings.morosityProlongedDays));
    this.categoryId.set(settings.fullMemberCategory?.id ?? null);
    this.conceptId.set(settings.enrollmentConcept?.id ?? null);
    for (const book of RECEIPT_BOOKS) {
      this.firstNumbers[book.key].set(String(settings.receiptBooks[book.key].nextNumber));
    }
    this.serverErrors.set({});
    this.saveError.set(null);
  }

  // ---- Guardar ---------------------------------------------------------------

  /** Si cambia la tolerancia, antes de guardar se advierte qué pasa con los socios con deuda. */
  protected requestSave(): void {
    if (!this.canSave()) {
      return;
    }
    if (this.toleranceChanged()) {
      this.confirmingTolerance.set(true);
    } else {
      void this.save();
    }
  }

  protected toleranceChanged(): boolean {
    return this.grace().trim() !== String(this.saved()?.gracePeriodDays);
  }

  protected toleranceMessage(): string {
    return `Pasás de ${this.saved()?.gracePeriodDays} a ${this.graceValue()} días de tolerancia. Desde que guardes, el estado de todos los socios con deuda se calcula con el valor nuevo: algunos pueden pasar de moroso a al día, o al revés.`;
  }

  protected async save(): Promise<void> {
    const saved = this.saved();
    if (!saved || this.saving()) {
      return;
    }
    this.confirmingTolerance.set(false);
    this.saving.set(true);
    this.saveError.set(null);
    try {
      const updated = await this.api.save(this.request(saved));
      this.reset(updated);
      this.justSaved.set(true);
    } catch (error) {
      await this.handleError(error);
    } finally {
      this.saving.set(false);
    }
  }

  private request(saved: ClubSettings): ClubSettingsRequest {
    const firstNumber = (key: ReceiptBookKey): number | null => {
      if (!this.bookEditable(key)) {
        return null;
      }
      const value = parseCount(this.firstNumbers[key]());
      return value === saved.receiptBooks[key].nextNumber ? null : value;
    };
    return {
      clubName: this.clubName().trim(),
      gracePeriodDays: Number(this.grace().trim()),
      paymentDueDay: Number(this.dueDay().trim()),
      morosityProlongedDays: Number(this.morosity().trim()),
      fullMemberCategoryId: this.categoryId(),
      enrollmentConceptId: this.conceptId(),
      receiptBooks: {
        desk: { firstNumber: firstNumber('desk') },
        collector: { firstNumber: firstNumber('collector') },
        income: { firstNumber: firstNumber('income') },
      },
    };
  }

  private async handleError(error: unknown): Promise<void> {
    const problem = asProblem(error);
    switch (problem?.code) {
      case 'VALIDATION_ERROR': {
        const fields = (problem.details?.['fields'] as string[] | undefined) ?? [];
        const errors: Partial<Record<Field, string>> = {};
        for (const field of fields) {
          if (field in SERVER_FIELD_MESSAGES) {
            errors[field as Field] = SERVER_FIELD_MESSAGES[field as Field];
          }
        }
        this.serverErrors.set(errors);
        if (Object.keys(errors).length === 0) {
          this.saveError.set('Hay datos inválidos. Revisalos y volvé a guardar.');
        }
        return;
      }
      case 'CATEGORY_INACTIVE':
        this.serverErrors.set({
          fullMemberCategoryId: 'Esa categoría se desactivó recién. Elegí otra.',
        });
        await this.refreshCatalogs();
        return;
      case 'INVALID_ENROLLMENT_CONCEPT':
        this.serverErrors.set({
          enrollmentConceptId:
            problem.details?.['reason'] === 'INACTIVE'
              ? 'Ese concepto se desactivó recién. Elegí otro.'
              : 'Ese concepto no es esporádico. Elegí otro.',
        });
        await this.refreshCatalogs();
        return;
      case 'FULL_MEMBER_CATEGORY_LOCKED':
        await this.refreshLocks();
        this.categoryId.set(this.saved()?.fullMemberCategory?.id ?? null);
        this.saveError.set(
          'Mientras editabas se creó un grupo: la categoría de socio pleno ya no se puede cambiar. Volvió a la que estaba; guardá de nuevo el resto.',
        );
        return;
      case 'RECEIPT_BOOK_LOCKED': {
        const book = RECEIPT_BOOKS.find((b) => b.code === problem.details?.['book']);
        await this.refreshLocks();
        this.saveError.set(
          `Mientras editabas se emitió el primer recibo de ${book ? `«${book.label}»` : 'un talonario'}: su numeración ya no se puede cambiar. Guardá de nuevo el resto.`,
        );
        return;
      }
      case 'FORBIDDEN':
        this.saveError.set('No tenés permiso para cambiar la configuración del club.');
        return;
      default:
        this.saveError.set('No pudimos guardar los cambios. Probá de nuevo en unos minutos.');
    }
  }

  /** Vuelve a leer qué está bloqueado sin perder lo que se estaba editando. */
  private async refreshLocks(): Promise<void> {
    try {
      const fresh = await this.api.get();
      const current = this.saved();
      this.saved.set(
        current
          ? { ...current, hasGroups: fresh.hasGroups, receiptBooks: fresh.receiptBooks }
          : fresh,
      );
    } catch {
      // Si no se pudo, queda lo que había: el servidor vuelve a rechazar al guardar.
    }
  }

  private async refreshCatalogs(): Promise<void> {
    try {
      const [categories, concepts] = await Promise.all([
        this.categoriesApi.list(),
        this.api.otherConcepts(),
      ]);
      this.categories.set(categories);
      this.concepts.set(concepts);
    } catch {
      // Se mantienen las listas que había.
    }
  }
}
