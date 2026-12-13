import { NgTemplateOutlet } from '@angular/common';
import {
  Component,
  ElementRef,
  OnInit,
  WritableSignal,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import {
  LucideArrowLeft,
  LucideCheck,
  LucideChevronDown,
  LucideCircleX,
  LucideInfo,
  LucideLink,
  LucidePencil,
  LucideRefreshCw,
  LucideSave,
  LucideTriangleAlert,
  LucideUserPlus,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { DateField } from '../../shared/date-field/date-field';
import { FieldError } from '../../shared/field-error/field-error';
import { ageOn, formatDate, parseDate, todayIso } from '../../shared/format/date';
import {
  DOCUMENT_TYPE_LABELS,
  DocumentType,
  formatDocument,
  formatPerson,
} from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import {
  ADULT_AGE,
  GuardianPersonRoles,
  GuardianPersonSearch,
  Ineligibility,
  ineligibility,
  resultDocument,
} from './guardian-person-search';
import { NoticePart, sharedDataNotice } from './guardian-roles';
import { Guardian, GuardiansService, LinkGuardianRequest } from './guardians.service';
import { MemberProfile, MembersService, PersonData, PersonResult } from './members.service';

const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;
const INVALID_DATE = 'Ingresá una fecha válida (DD/MM/AAAA).';
const REVIEW = 'Revisá este dato.';

/** Mensaje de dato faltante de cada campo de la persona. */
const REQUIRED_MESSAGES: Record<string, string> = {
  firstName: 'Ingresá el nombre.',
  lastName: 'Ingresá el apellido.',
  documentNumber: 'Ingresá el número de documento.',
  birthDate: 'Ingresá la fecha de nacimiento.',
  email: 'Ingresá el email.',
  phone: 'Ingresá el teléfono.',
};

/** Por qué no se puede vincular a la persona elegida. */
const INELIGIBLE_MESSAGES: Record<Ineligibility, string> = {
  self: 'Es el propio socio: no puede ser su responsable.',
  already: 'Esta persona ya es responsable de este socio.',
  minor: 'Es menor de edad: un responsable tiene que ser mayor.',
};

/** Sin puntos ni espacios y en mayúsculas, como lo guarda el servidor. */
function normalizeDocument(value: string): string {
  return value.replace(/[.\s]/g, '').toUpperCase();
}

/** `Un responsable tiene que ser mayor de edad. Con esta fecha tiene 16 años.` */
function underageMessage(birthIso: string | null): string {
  const base = 'Un responsable tiene que ser mayor de edad.';
  if (!birthIso) {
    return base;
  }
  const age = ageOn(birthIso, todayIso());
  return `${base} Con esta fecha tiene ${age} ${age === 1 ? 'año' : 'años'}.`;
}

/** Quien ya tiene el documento o el mail: el resultado del buscador o el detalle del 409. */
interface Holder {
  id: number;
  firstName: string;
  lastName: string;
  documentType?: DocumentType | null;
  documentNumber?: string | null;
  /** La persona completa, si se la encontró con el buscador. */
  person: PersonResult | null;
}

type Mode = 'search' | 'selected' | 'create';

/**
 * Modal «Vincular responsable» y «Editar responsable» (US-9). Vincular elige
 * una persona ya cargada, de cualquier rol, completándole los datos que le
 * falten, o crea una nueva en la misma operación. Editar corrige los datos de
 * la persona, que cambian en todos los lugares donde figura, y la relación
 * con este socio.
 */
@Component({
  selector: 'app-guardian-form-dialog',
  imports: [
    NgTemplateOutlet,
    DateField,
    FieldError,
    Modal,
    GuardianPersonRoles,
    GuardianPersonSearch,
    LucideArrowLeft,
    LucideCheck,
    LucideChevronDown,
    LucideCircleX,
    LucideInfo,
    LucideLink,
    LucideRefreshCw,
    LucideSave,
    LucideTriangleAlert,
    LucideUserPlus,
    LucideX,
  ],
  templateUrl: './guardian-form-dialog.html',
})
export class GuardianFormDialog implements OnInit {
  private readonly api = inject(GuardiansService);
  private readonly peopleApi = inject(MembersService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  readonly member = input.required<MemberProfile>();
  /** Los responsables actuales del socio. */
  readonly guardians = input.required<Guardian[]>();
  /** El responsable a editar; sin él, se vincula uno. */
  readonly guardian = input<Guardian | null>(null);

  readonly saved = output<Guardian>();
  readonly closed = output<void>();

  protected readonly today = todayIso();
  protected readonly icons = { link: LucideLink, edit: LucidePencil };
  protected readonly documentTypes = Object.entries(DOCUMENT_TYPE_LABELS) as [
    DocumentType,
    string,
  ][];
  protected readonly formatPerson = formatPerson;
  protected readonly resultDocument = resultDocument;
  protected readonly ineligibleMessages = INELIGIBLE_MESSAGES;

  protected readonly inputClass =
    'h-10 w-full rounded-md border bg-white px-3 text-sm outline-none';
  protected readonly linkButton =
    'inline-flex flex-none cursor-pointer items-center gap-1.5 self-start text-sm font-semibold whitespace-nowrap text-neutral-900 hover:underline hover:underline-offset-2 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900';

  protected readonly isEdit = computed(() => this.guardian() !== null);
  protected readonly guardianPersonIds = computed(() =>
    this.guardians().map((guardian) => guardian.person.id),
  );
  /** Dónde más figura la persona que se edita; vacío si solo es responsable de este socio. */
  protected readonly notice = computed<NoticePart[]>(() => {
    const guardian = this.guardian();
    return guardian ? sharedDataNotice(guardian, this.member().id) : [];
  });

  // ---- Persona -----------------------------------------------------------

  protected readonly mode = signal<Mode>('search');
  protected readonly selected = signal<PersonResult | null>(null);
  /** Lo que el servidor dijo de la persona elegida; manda sobre lo que se dedujo del buscador. */
  private readonly rejectedSelection = signal<Ineligibility | null>(null);

  /** Persona nueva o la del responsable que se edita. */
  protected readonly firstName = signal('');
  protected readonly lastName = signal('');
  protected readonly documentType = signal<DocumentType>('DNI');
  protected readonly documentNumber = signal('');
  protected readonly birthDate = signal('');
  protected readonly email = signal('');
  protected readonly phone = signal('');
  protected readonly address = signal('');

  /** Lo que se completa de la persona elegida. */
  protected readonly completeBirthDate = signal('');
  protected readonly completeEmail = signal('');
  protected readonly completePhone = signal('');

  protected readonly relationship = signal('');

  // ---- Estado ------------------------------------------------------------

  private readonly touched = signal<ReadonlySet<string>>(new Set());
  /** Lo que rechazó el servidor, por campo del pedido; se borra al editar el campo. */
  private readonly serverErrors = signal<Readonly<Record<string, string>>>({});
  protected readonly duplicate = signal<Holder | null>(null);
  /** Otra persona ya tiene el mail de la persona nueva: es un aviso, no un error. */
  protected readonly emailHolder = signal<Holder | null>(null);
  protected readonly failure = signal<'generic' | 'forbidden' | 'not-found' | 'not-minor' | null>(
    null,
  );
  protected readonly saving = signal(false);
  /** Solo vale la última verificación de documento. */
  private lastDocumentCheck = 0;

  /** Los datos de la persona se cargan: persona nueva, o la del responsable que se edita. */
  protected readonly editsPerson = computed(() => this.isEdit() || this.mode() === 'create');

  /** Qué datos le faltan a la persona elegida: solo esos se piden. */
  protected readonly missing = computed(() => {
    const person = this.selected();
    return {
      birthDate: !!person && !person.birthDate,
      email: !!person && !person.email,
      phone: !!person && !person.phone,
    };
  });
  protected readonly missingAny = computed(() => {
    const missing = this.missing();
    return missing.birthDate || missing.email || missing.phone;
  });

  /** Por qué no se puede vincular a la persona elegida; `null` si se puede. */
  protected readonly selectionProblem = computed<Ineligibility | null>(() => {
    const person = this.selected();
    if (this.mode() !== 'selected' || !person) {
      return null;
    }
    return (
      this.rejectedSelection() ??
      ineligibility(person, this.member().person.id, this.guardianPersonIds())
    );
  });

  /** Errores que se ven sin ir al servidor, por campo del pedido. */
  private readonly clientErrors = computed<Record<string, string>>(() => {
    const errors: Record<string, string> = {};
    if (!this.isEdit() && this.mode() === 'search') {
      errors['person'] = 'Elegí a la persona o creá una nueva.';
    }
    if (this.editsPerson()) {
      const values: Record<string, string> = {
        firstName: this.firstName(),
        lastName: this.lastName(),
        documentNumber: this.documentNumber(),
        phone: this.phone(),
      };
      for (const [key, value] of Object.entries(values)) {
        if (!value.trim()) {
          errors[`person.${key}`] = REQUIRED_MESSAGES[key];
        }
      }
      this.checkBirthDate(errors, 'person.birthDate', this.birthDate());
      this.checkEmail(errors, 'person.email', this.email());
    }
    if (this.mode() === 'selected' && !this.isEdit()) {
      const missing = this.missing();
      if (missing.birthDate) {
        this.checkBirthDate(errors, 'complete.birthDate', this.completeBirthDate());
      }
      if (missing.email) {
        this.checkEmail(errors, 'complete.email', this.completeEmail());
      }
      if (missing.phone && !this.completePhone().trim()) {
        errors['complete.phone'] = REQUIRED_MESSAGES['phone'];
      }
    }
    return errors;
  });

  protected readonly canSubmit = computed(
    () =>
      !this.saving() &&
      Object.keys(this.clientErrors()).length === 0 &&
      Object.keys(this.serverErrors()).length === 0 &&
      this.duplicate() === null &&
      this.emailHolder() === null &&
      this.selectionProblem() === null,
  );

  ngOnInit(): void {
    const guardian = this.guardian();
    if (guardian) {
      const person = guardian.person;
      this.firstName.set(person.firstName);
      this.lastName.set(person.lastName);
      this.documentType.set(person.documentType ?? 'DNI');
      this.documentNumber.set(person.documentNumber ?? '');
      this.birthDate.set(person.birthDate ? formatDate(person.birthDate) : '');
      this.email.set(person.email ?? '');
      this.phone.set(person.phone ?? '');
      this.address.set(person.address ?? '');
      this.relationship.set(guardian.relationship ?? '');
    }
  }

  private checkBirthDate(errors: Record<string, string>, field: string, text: string): void {
    const birth = parseDate(text);
    if (birth === null) {
      errors[field] = REQUIRED_MESSAGES['birthDate'];
    } else if (birth === 'invalid') {
      errors[field] = INVALID_DATE;
    } else if (birth > this.today) {
      errors[field] = 'La fecha de nacimiento no puede ser posterior a hoy.';
    } else if (ageOn(birth, this.today) < ADULT_AGE) {
      errors[field] = underageMessage(birth);
    }
  }

  private checkEmail(errors: Record<string, string>, field: string, text: string): void {
    const email = text.trim();
    if (!email) {
      errors[field] = REQUIRED_MESSAGES['email'];
    } else if (!EMAIL.test(email)) {
      errors[field] = 'Ingresá un email válido.';
    }
  }

  // ---- Mensajes de error -------------------------------------------------

  /** Error visible de un campo: el del servidor o, después de recorrerlo, el propio. */
  protected error(field: string): string | null {
    return (
      this.serverErrors()[field] ??
      (this.touched().has(field) ? (this.clientErrors()[field] ?? null) : null)
    );
  }

  protected border(field: string, forceError = false): string {
    return forceError || this.error(field)
      ? 'border-danger'
      : 'border-neutral-200 hover:border-neutral-300 focus:border-neutral-900';
  }

  protected touch(field: string): void {
    if (!this.touched().has(field)) {
      this.touched.update((set) => new Set(set).add(field));
    }
  }

  /** Al editar un campo se olvida lo que el servidor dijo de él. */
  protected edit(field: string, target: WritableSignal<string>, value: string): void {
    target.set(value);
    if (this.serverErrors()[field]) {
      this.serverErrors.update((errors) => {
        const next = { ...errors };
        delete next[field];
        return next;
      });
    }
    if (field === 'person.documentNumber') {
      this.duplicate.set(null);
      this.lastDocumentCheck++;
    }
    if (field === 'person.email') {
      this.emailHolder.set(null);
    }
    this.failure.set(null);
  }

  /** Una fecha completa ya se puede juzgar, aunque no se haya salido del campo. */
  protected onDate(field: string, target: WritableSignal<string>, value: string): void {
    this.edit(field, target, value);
    if (value.length === 10) {
      this.touch(field);
    }
  }

  protected onDocumentType(value: string): void {
    this.documentType.set(value as DocumentType);
    this.duplicate.set(null);
    this.lastDocumentCheck++;
    void this.checkDocument();
  }

  protected holderDocument(): string {
    return formatDocument(this.documentType(), normalizeDocument(this.documentNumber()));
  }

  /** El documento de quien ya tiene el mail, entre paréntesis: ` (DNI 14.551.209)`. */
  protected emailHolderDocument(holder: Holder): string {
    return holder.documentNumber
      ? ` (${formatDocument(holder.documentType ?? null, holder.documentNumber)})`
      : '';
  }

  // ---- Persona: acciones -------------------------------------------------

  protected select(person: PersonResult): void {
    this.selected.set(person);
    this.mode.set('selected');
    this.rejectedSelection.set(null);
    this.completeBirthDate.set('');
    this.completeEmail.set('');
    this.completePhone.set('');
    this.duplicate.set(null);
    this.emailHolder.set(null);
    this.failure.set(null);
    this.clearErrors('complete');
  }

  protected change(): void {
    this.selected.set(null);
    this.rejectedSelection.set(null);
    this.mode.set('search');
    this.failure.set(null);
    this.clearErrors('complete');
  }

  protected createPerson(): void {
    this.selected.set(null);
    this.rejectedSelection.set(null);
    this.mode.set('create');
    this.failure.set(null);
  }

  protected backToSearch(): void {
    this.mode.set('search');
    this.duplicate.set(null);
    this.emailHolder.set(null);
    this.failure.set(null);
    this.clearErrors('person');
  }

  /**
   * Al salir del número de documento se busca si otra persona ya lo tiene,
   * antes de confirmar. Si no se puede saber, lo dice el servidor al confirmar.
   */
  protected async checkDocument(): Promise<void> {
    this.touch('person.documentNumber');
    const number = normalizeDocument(this.documentNumber());
    if (!number) {
      return;
    }
    const type = this.documentType();
    const check = ++this.lastDocumentCheck;
    try {
      const self = this.guardian()?.person.id ?? null;
      const holder = (await this.peopleApi.searchPeople(number)).find(
        (person) =>
          person.id !== self &&
          person.documentNumber !== null &&
          normalizeDocument(person.documentNumber) === number &&
          (person.documentType ?? 'DNI') === type,
      );
      if (check === this.lastDocumentCheck && holder) {
        this.duplicate.set({ ...holder, person: holder });
      }
    } catch {
      // Lo verifica el servidor al confirmar.
    }
  }

  /** «Vincular a esta persona»: la que ya tiene el documento pasa a ser la elegida. */
  protected async useDocumentHolder(): Promise<void> {
    const holder = this.duplicate();
    if (holder) {
      this.select(
        holder.person ??
          (await this.findPerson(holder, () =>
            this.peopleApi.searchPeople(normalizeDocument(this.documentNumber())),
          )),
      );
    }
  }

  /** «Usar esta persona»: la que ya tiene el mail pasa a ser la elegida. */
  protected async useEmailHolder(): Promise<void> {
    const holder = this.emailHolder();
    if (holder) {
      this.select(
        await this.findPerson(holder, () => this.peopleApi.findPeopleByEmail(this.email().trim())),
      );
    }
  }

  /** La persona completa, con sus roles y sus datos; si no se la encuentra, lo que se sabe de ella. */
  private async findPerson(
    holder: Holder,
    search: () => Promise<PersonResult[]>,
  ): Promise<PersonResult> {
    try {
      const found = (await search()).find((person) => person.id === holder.id);
      if (found) {
        return found;
      }
    } catch {
      // Se sigue con lo que se sabe; el servidor verifica todo al confirmar.
    }
    return {
      id: holder.id,
      firstName: holder.firstName,
      lastName: holder.lastName,
      documentType: holder.documentType ?? this.documentType(),
      documentNumber: holder.documentNumber ?? normalizeDocument(this.documentNumber()),
      birthDate: null,
      email: null,
      phone: null,
      address: null,
      member: null,
      isTeacher: false,
      isGuardian: false,
      thirdParty: null,
      isCollector: false,
      user: null,
    };
  }

  // ---- Confirmar ---------------------------------------------------------

  protected async submit(event: Event): Promise<void> {
    event.preventDefault();
    await this.save(false);
  }

  /** «Crear igual»: crea la persona nueva aunque otra ya tenga ese mail. */
  protected async createAnyway(): Promise<void> {
    this.emailHolder.set(null);
    await this.save(true);
  }

  private async save(allowDuplicateEmail: boolean): Promise<void> {
    if (!this.canSubmit()) {
      return;
    }
    this.saving.set(true);
    this.failure.set(null);
    const memberId = this.member().id;
    const relationship = this.relationship().trim() || null;
    try {
      const guardian = this.guardian();
      const saved = guardian
        ? await this.api.update(memberId, guardian.id, {
            person: this.personData(),
            relationship,
          })
        : await this.api.link(memberId, {
            personId: this.mode() === 'selected' ? this.selected()!.id : null,
            person: this.mode() === 'create' ? this.personData() : null,
            complete: this.mode() === 'selected' ? this.completeData() : null,
            relationship,
            allowDuplicateEmail,
          });
      this.saved.emit(saved);
    } catch (error) {
      this.showError(error);
      this.focusFirstError();
    } finally {
      this.saving.set(false);
    }
  }

  private personData(): PersonData {
    const text = (value: string) => value.trim() || null;
    return {
      firstName: text(this.firstName()),
      lastName: text(this.lastName()),
      documentType: this.documentType(),
      documentNumber: text(this.documentNumber()),
      birthDate: parseDate(this.birthDate()) as string | null,
      email: text(this.email()),
      phone: text(this.phone()),
      address: text(this.address()),
    };
  }

  /** Solo los datos que le faltan a la persona elegida. */
  private completeData(): NonNullable<LinkGuardianRequest['complete']> {
    const missing = this.missing();
    return {
      birthDate: missing.birthDate ? (parseDate(this.completeBirthDate()) as string | null) : null,
      email: missing.email ? this.completeEmail().trim() || null : null,
      phone: missing.phone ? this.completePhone().trim() || null : null,
    };
  }

  private showError(error: unknown): void {
    const problem = asProblem(error);
    const details = problem?.details ?? {};
    const fields = (details['fields'] as string[] | undefined) ?? [];
    switch (problem?.code) {
      case 'VALIDATION_ERROR': {
        // Lo que se ve en un campo se marca ahí; lo demás, en el aviso general.
        const visible = fields.filter((field) => this.isVisibleField(field));
        this.serverErrors.set(Object.fromEntries(visible.map((field) => [field, REVIEW])));
        if (visible.length < fields.length || fields.length === 0) {
          this.failure.set('generic');
        }
        break;
      }
      case 'GUARDIAN_UNDERAGE': {
        const field = fields[0] ?? '';
        if (this.isVisibleField(field)) {
          const text = field === 'complete.birthDate' ? this.completeBirthDate() : this.birthDate();
          const birth = parseDate(text);
          this.serverErrors.set({
            [field]: underageMessage(birth === 'invalid' ? null : birth),
          });
        } else {
          this.rejectedSelection.set('minor');
        }
        break;
      }
      case 'GUARDIAN_IS_MEMBER':
        this.rejectedSelection.set('self');
        break;
      case 'ALREADY_GUARDIAN':
        this.rejectedSelection.set('already');
        break;
      case 'DUPLICATE_DOCUMENT': {
        const holder = details['person'] as Omit<Holder, 'person'> | undefined;
        this.duplicate.set(
          holder
            ? { ...holder, person: null }
            : { id: 0, firstName: '', lastName: '', person: null },
        );
        break;
      }
      case 'POSSIBLE_DUPLICATE_EMAIL': {
        const holder = details['person'] as Omit<Holder, 'person'> | undefined;
        if (holder) {
          this.emailHolder.set({ ...holder, person: null });
        } else {
          this.failure.set('generic');
        }
        break;
      }
      case 'MEMBER_NOT_MINOR':
        this.failure.set('not-minor');
        break;
      case 'MEMBER_NOT_FOUND':
      case 'GUARDIAN_NOT_FOUND':
        this.failure.set('not-found');
        break;
      case 'FORBIDDEN':
        this.failure.set('forbidden');
        break;
      default:
        this.failure.set('generic');
    }
  }

  /** Si el campo del pedido tiene un lugar en la pantalla. */
  private isVisibleField(field: string): boolean {
    if (field === 'relationship') {
      return true;
    }
    if (field.startsWith('person.')) {
      return this.editsPerson();
    }
    if (field.startsWith('complete.') && this.mode() === 'selected' && !this.isEdit()) {
      const key = field.slice('complete.'.length) as 'birthDate' | 'email' | 'phone';
      return this.missing()[key] === true;
    }
    return false;
  }

  private clearErrors(prefix: string): void {
    this.serverErrors.update((errors) =>
      Object.fromEntries(Object.entries(errors).filter(([key]) => !key.startsWith(prefix))),
    );
  }

  /** El cuerpo del modal scrollea hasta el primer error. */
  private focusFirstError(): void {
    setTimeout(() => {
      const target = this.host.nativeElement.querySelector<HTMLElement>(
        '[aria-invalid="true"], [data-error]',
      );
      target?.scrollIntoView?.({ block: 'center' });
      target?.focus?.();
    });
  }
}
