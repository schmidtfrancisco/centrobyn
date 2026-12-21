import {
  Component,
  ElementRef,
  OnDestroy,
  OnInit,
  WritableSignal,
  computed,
  inject,
  signal,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  LucideArrowLeft,
  LucideBadgeDollarSign,
  LucideCheck,
  LucideChevronDown,
  LucideCircleCheck,
  LucideCircleDashed,
  LucideCircleX,
  LucideEye,
  LucideInfo,
  LucideLightbulb,
  LucideLoaderCircle,
  LucidePlus,
  LucideSearch,
  LucideSearchX,
  LucideTriangleAlert,
  LucideUser,
  LucideUserCheck,
  LucideUserPlus,
  LucideUsersRound,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { NgTemplateOutlet } from '@angular/common';
import { DateField } from '../../shared/date-field/date-field';
import { FieldError } from '../../shared/field-error/field-error';
import { ageOn, formatDate, monthName, parseDate, todayIso } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import {
  DOCUMENT_TYPE_LABELS,
  DocumentType,
  formatMemberNumber,
  formatPerson,
} from '../../shared/format/person';
import {
  MemberCategoriesService,
  MemberCategory,
} from '../member-categories/member-categories.service';
import {
  CreatedMember,
  FamilyGroup,
  MemberRequest,
  MembersService,
  MemberStatus,
  PersonData,
  PersonResult,
} from './members.service';
import { SEARCH_DELAY_MS, PersonSearch } from './person-search';
import { personMeta } from './person-meta';

export const ADULT_AGE = 18;
export const RELATIONSHIPS = ['Madre', 'Padre', 'Tutor'];
const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;

/** Por qué no se puede cobrar la inscripción (el `reason` de `ENROLLMENT_NOT_CONFIGURED`). */
export type EnrollmentProblem = 'NOT_SET' | 'INACTIVE' | 'NO_ACCOUNT' | 'NO_PRICE';

const ENROLLMENT_MESSAGES: Record<EnrollmentProblem, string> = {
  NOT_SET: 'No se puede dar de alta: falta configurar el concepto de inscripción del club.',
  INACTIVE: 'No se puede dar de alta: el concepto de inscripción del club está desactivado.',
  NO_ACCOUNT: 'No se puede dar de alta: el concepto de inscripción no tiene cuenta de ingreso.',
  NO_PRICE: 'No se puede dar de alta: el concepto de inscripción no tiene precio vigente.',
};

/** Mensaje de dato faltante de cada campo del pedido. */
const REQUIRED_MESSAGES: Record<string, string> = {
  firstName: 'Ingresá el nombre.',
  lastName: 'Ingresá el apellido.',
  documentNumber: 'Ingresá el número de documento.',
  birthDate: 'Ingresá la fecha de nacimiento.',
  email: 'Ingresá el email.',
  phone: 'Ingresá el teléfono.',
};

type Mode = 'search' | 'selected' | 'create';

/** Los datos que se cargan de una persona nueva (o los que se completan de una existente). */
class PersonForm {
  readonly firstName = signal('');
  readonly lastName = signal('');
  readonly documentType = signal<DocumentType>('DNI');
  readonly documentNumber = signal('');
  readonly birthDate = signal('');
  readonly email = signal('');
  readonly phone = signal('');
  readonly address = signal('');

  reset(): void {
    for (const field of [
      this.firstName,
      this.lastName,
      this.documentNumber,
      this.birthDate,
      this.email,
      this.phone,
      this.address,
    ]) {
      field.set('');
    }
    this.documentType.set('DNI');
  }
}

/** Una persona que ya tiene ese documento (detalle de `DUPLICATE_DOCUMENT`). */
interface DocumentHolder {
  id: number;
  firstName: string;
  lastName: string;
  member: { id: number; memberNumber: number } | null;
}

/**
 * Hoja de alta de socio (US-1): persona (buscada o nueva), categoría y alta,
 * responsable si es menor y grupo familiar opcional. Todo se confirma junto:
 * el servidor crea la persona, el socio, el responsable, el grupo y el cargo
 * de inscripción en una sola operación.
 */
@Component({
  selector: 'app-new-member',
  imports: [
    NgTemplateOutlet,
    RouterLink,
    DateField,
    FieldError,
    PersonSearch,
    LucideArrowLeft,
    LucideBadgeDollarSign,
    LucideCheck,
    LucideChevronDown,
    LucideCircleCheck,
    LucideCircleDashed,
    LucideCircleX,
    LucideEye,
    LucideInfo,
    LucideLightbulb,
    LucideLoaderCircle,
    LucidePlus,
    LucideSearch,
    LucideSearchX,
    LucideTriangleAlert,
    LucideUser,
    LucideUserCheck,
    LucideUserPlus,
    LucideUsersRound,
    LucideX,
  ],
  templateUrl: './new-member.html',
  host: { class: 'flex flex-1 flex-col gap-6 short:gap-4' },
})
export class NewMember implements OnInit, OnDestroy {
  private readonly api = inject(MembersService);
  private readonly categoriesApi = inject(MemberCategoriesService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  protected readonly today = todayIso();
  protected readonly documentTypes = Object.entries(DOCUMENT_TYPE_LABELS) as [
    DocumentType,
    string,
  ][];
  protected readonly relationships = RELATIONSHIPS;
  protected readonly enrollmentMessages = ENROLLMENT_MESSAGES;

  protected readonly linkButton =
    'inline-flex cursor-pointer items-center gap-1.5 text-sm font-semibold whitespace-nowrap text-neutral-900 hover:underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900';
  protected readonly secondaryButton =
    'inline-flex h-10 flex-none cursor-pointer items-center justify-center gap-2 rounded-md border border-neutral-300 bg-white px-4 text-sm font-semibold whitespace-nowrap text-neutral-900 enabled:hover:border-neutral-900 enabled:hover:bg-neutral-100 disabled:cursor-not-allowed disabled:opacity-50';
  protected readonly inputClass =
    'h-10 w-full rounded-md border bg-white px-3 text-sm outline-none';
  protected readonly selectClass =
    'h-10 w-full cursor-pointer appearance-none rounded-md border bg-white pr-9 pl-3 text-sm outline-none';

  /** Borde del campo según tenga error o no. */
  protected border(field: string): string {
    return this.error(field)
      ? 'border-danger'
      : 'border-neutral-200 hover:border-neutral-300 focus:border-neutral-900';
  }

  protected readonly neutralBadge =
    'inline-flex items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold text-neutral-600';

  // ---- 1. Persona ----------------------------------------------------------

  protected readonly personMode = signal<Mode>('search');
  protected readonly selectedPerson = signal<PersonResult | null>(null);
  protected readonly person = new PersonForm();
  /** Otra persona con el mail que se cargó: se avisa, no se bloquea. */
  protected readonly personEmailMatch = signal<PersonResult | null>(null);
  protected readonly alreadyMember = signal<{
    id: number;
    memberNumber: number;
    status: MemberStatus;
  } | null>(null);

  // ---- 2. Categoría y alta -------------------------------------------------

  protected readonly categories = signal<MemberCategory[]>([]);
  protected readonly categoriesStatus = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly categoryId = signal<number | null>(null);
  protected readonly joinedOn = signal(formatDate(this.today));
  protected readonly memberNumber = signal('');
  protected readonly enrollmentFee = signal<number | null>(null);
  protected readonly enrollmentProblem = signal<EnrollmentProblem | null>(null);
  protected readonly periodProblem = signal<{ year: number; month: number } | null>(null);

  // ---- 3. Responsable ------------------------------------------------------

  protected readonly guardianMode = signal<Mode>('search');
  protected readonly selectedGuardian = signal<PersonResult | null>(null);
  protected readonly guardian = new PersonForm();
  protected readonly guardianEmailMatch = signal<PersonResult | null>(null);
  protected readonly relationship = signal(RELATIONSHIPS[0]);

  // ---- 4. Grupo familiar ---------------------------------------------------

  protected readonly groupMode = signal<Mode>('search');
  protected readonly selectedGroup = signal<FamilyGroup | null>(null);
  protected readonly groupName = signal('');
  protected readonly groupQuery = signal('');
  protected readonly groupResults = signal<FamilyGroup[]>([]);
  protected readonly groupStatus = signal<'idle' | 'loading' | 'ready' | 'error'>('idle');
  /** Grupos de los socios de los que el responsable elegido ya es responsable. */
  protected readonly suggestedGroups = signal<FamilyGroup[]>([]);
  /** La secretaría ya tocó el grupo: la sugerencia no lo cambia más. */
  private groupChosenByHand = false;
  private groupTimer: ReturnType<typeof setTimeout> | null = null;
  private lastGroupSearch = 0;

  // ---- Envío ---------------------------------------------------------------

  protected readonly submitted = signal(false);
  private readonly touched = signal<ReadonlySet<string>>(new Set());
  /** Lo que rechazó el servidor, por campo del pedido; se borra al editar el campo. */
  protected readonly serverErrors = signal<Readonly<Record<string, string>>>({});
  protected readonly duplicateDocument = signal<{ field: string; holder: DocumentHolder } | null>(
    null,
  );
  protected readonly guardianRequired = signal(false);
  protected readonly failure = signal<'generic' | 'forbidden' | null>(null);
  protected readonly saving = signal(false);
  protected readonly created = signal<CreatedMember | null>(null);

  // ---- Derivados -----------------------------------------------------------

  protected readonly activeCategories = computed(() => this.categories().filter((c) => c.isActive));

  protected readonly category = computed(
    () => this.categories().find((c) => c.id === this.categoryId()) ?? null,
  );

  /** La persona elegida no tiene documento: hay que cargarlo. */
  protected readonly needsDocument = computed(() => !this.selectedPerson()?.documentNumber);
  protected readonly needsBirthDate = computed(() => !this.selectedPerson()?.birthDate);
  protected readonly selectedIncomplete = computed(
    () => this.selectedPerson() !== null && (this.needsDocument() || this.needsBirthDate()),
  );

  /** Fecha de nacimiento conocida o cargada (`AAAA-MM-DD`), si es válida. */
  private readonly birthDate = computed(() => {
    const known = this.personMode() === 'selected' ? this.selectedPerson()?.birthDate : null;
    if (known) {
      return known;
    }
    const parsed = parseDate(this.person.birthDate());
    return parsed === 'invalid' ? null : parsed;
  });

  protected readonly isMinor = computed(() => {
    const birth = this.birthDate();
    return birth !== null && birth <= this.today && ageOn(birth, this.today) < ADULT_AGE;
  });

  /** Sin concepto de inscripción usable no se puede dar de alta en la categoría elegida. */
  protected readonly enrollmentBlocked = computed(
    () => this.category()?.chargesEnrollment === true && this.enrollmentProblem() !== null,
  );

  protected readonly personName = computed(() => {
    const selected = this.selectedPerson();
    if (this.personMode() === 'selected' && selected) {
      return formatPerson(selected);
    }
    const first = this.person.firstName().trim();
    const last = this.person.lastName().trim();
    return first && last ? formatPerson({ firstName: first, lastName: last }) : null;
  });

  protected readonly guardianName = computed(() => {
    const selected = this.selectedGuardian();
    if (this.guardianMode() === 'selected' && selected) {
      return formatPerson(selected);
    }
    const first = this.guardian.firstName().trim();
    const last = this.guardian.lastName().trim();
    return this.guardianMode() === 'create' && first && last
      ? formatPerson({ firstName: first, lastName: last })
      : null;
  });

  /** A nombre de quién sale el cargo de inscripción: el responsable de un menor, o el socio. */
  protected readonly billedToName = computed(() =>
    this.isMinor() ? this.guardianName() : this.personName(),
  );

  protected readonly enrollmentNotice = computed(() => {
    const fee = this.enrollmentFee();
    if (!this.category()?.chargesEnrollment || fee === null || this.enrollmentBlocked()) {
      return null;
    }
    return fee > 0 ? formatMoney(fee) : null;
  });

  protected readonly groupStep = computed(() => (this.isMinor() ? 4 : 3));

  /** Errores que se ven sin ir al servidor, por campo del pedido. */
  private readonly clientErrors = computed<Record<string, string>>(() => {
    const errors: Record<string, string> = {};
    const mode = this.personMode();
    if (mode === 'search') {
      errors['person'] = 'Buscá a la persona o creá una nueva.';
    } else if (mode === 'create') {
      this.checkPerson('person', this.person, false, errors);
    } else if (this.selectedPerson()) {
      if (this.needsDocument() && !this.person.documentNumber().trim()) {
        errors['person.documentNumber'] = REQUIRED_MESSAGES['documentNumber'];
      }
      if (this.needsBirthDate()) {
        this.checkBirthDate('person.birthDate', this.person.birthDate(), errors);
      }
    }
    if (this.categoryId() === null) {
      errors['categoryId'] = 'Elegí una categoría.';
    }
    const joined = parseDate(this.joinedOn());
    if (joined === null) {
      errors['joinedOn'] = 'Ingresá la fecha de alta.';
    } else if (joined === 'invalid') {
      errors['joinedOn'] = 'Ingresá una fecha válida (DD/MM/AAAA).';
    } else if (joined > this.today) {
      errors['joinedOn'] = 'La fecha de alta no puede ser posterior a hoy.';
    }
    if (!this.memberNumber()) {
      errors['memberNumber'] = 'Ingresá el número de socio.';
    } else if (Number(this.memberNumber()) <= 0) {
      errors['memberNumber'] = 'El número de socio tiene que ser mayor que cero.';
    }
    if (this.isMinor()) {
      if (this.guardianMode() === 'search') {
        errors['guardian'] = 'Un socio menor de edad necesita un responsable.';
      } else if (this.guardianMode() === 'create') {
        this.checkPerson('guardian.person', this.guardian, true, errors);
      }
    }
    if (this.groupMode() === 'create' && !this.groupName().trim()) {
      errors['familyGroup.name'] = 'Ingresá el nombre del grupo.';
    }
    return errors;
  });

  /** Paso completo: ya hay persona y no le queda ningún error, propio ni del servidor. */
  private stepComplete(prefix: 'person' | 'guardian'): boolean {
    const inStep = (field: string) => field === prefix || field.startsWith(prefix + '.');
    const duplicate = this.duplicateDocument();
    return (
      !Object.keys(this.clientErrors()).some(inStep) &&
      !Object.keys(this.serverErrors()).some(inStep) &&
      !(duplicate && inStep(duplicate.field))
    );
  }

  protected readonly personDone = computed(
    () =>
      this.personMode() !== 'search' &&
      this.alreadyMember() === null &&
      this.stepComplete('person'),
  );

  protected readonly guardianDone = computed(
    () => this.guardianMode() !== 'search' && this.stepComplete('guardian'),
  );

  protected readonly canSubmit = computed(
    () =>
      !this.saving() &&
      !this.enrollmentBlocked() &&
      this.duplicateDocument() === null &&
      this.alreadyMember() === null,
  );

  // ---- Inicio --------------------------------------------------------------

  ngOnInit(): void {
    void this.loadCategories();
    void this.loadNextNumber();
  }

  ngOnDestroy(): void {
    if (this.groupTimer) {
      clearTimeout(this.groupTimer);
    }
  }

  private async loadCategories(): Promise<void> {
    try {
      this.categories.set(await this.categoriesApi.list());
      this.categoriesStatus.set('ready');
    } catch {
      this.categoriesStatus.set('error');
    }
  }

  private async loadNextNumber(): Promise<void> {
    try {
      this.memberNumber.set(String(await this.api.nextNumber()));
    } catch {
      // Sin sugerencia: se escribe a mano.
    }
  }

  private async loadEnrollmentFee(): Promise<void> {
    try {
      this.enrollmentFee.set(await this.api.enrollmentFee());
      this.enrollmentProblem.set(null);
    } catch (error) {
      const problem = asProblem(error);
      if (problem?.code === 'ENROLLMENT_NOT_CONFIGURED') {
        this.enrollmentProblem.set(problem.details?.['reason'] as EnrollmentProblem);
      }
    }
  }

  // ---- Mensajes de error ---------------------------------------------------

  /** Error visible de un campo: el del servidor o, después de recorrerlo o de confirmar, el propio. */
  protected error(field: string): string | null {
    const server = this.serverErrors()[field];
    if (server) {
      return server;
    }
    return this.submitted() || this.touched().has(field)
      ? (this.clientErrors()[field] ?? null)
      : null;
  }

  protected touch(field: string): void {
    if (!this.touched().has(field)) {
      this.touched.update((set) => new Set(set).add(field));
    }
  }

  /** Al editar un campo se olvida lo que el servidor dijo de él. */
  protected edited(field: string): void {
    if (this.serverErrors()[field]) {
      this.serverErrors.update((errors) => {
        const next = { ...errors };
        delete next[field];
        return next;
      });
    }
    if (this.duplicateDocument()?.field === field) {
      this.duplicateDocument.set(null);
    }
  }

  /** Una fecha completa ya se puede juzgar, aunque no se haya salido del campo. */
  protected onDate(field: string, target: WritableSignal<string>, value: string): void {
    target.set(value);
    this.edited(field);
    if (value.length === 10) {
      this.touch(field);
    }
  }

  private checkPerson(
    prefix: string,
    form: PersonForm,
    contactRequired: boolean,
    errors: Record<string, string>,
  ): void {
    for (const key of ['firstName', 'lastName', 'documentNumber'] as const) {
      if (!form[key]().trim()) {
        errors[`${prefix}.${key}`] = REQUIRED_MESSAGES[key];
      }
    }
    this.checkBirthDate(`${prefix}.birthDate`, form.birthDate(), errors);
    const email = form.email().trim();
    if (email && !EMAIL.test(email)) {
      errors[`${prefix}.email`] = 'Ingresá un email válido.';
    } else if (!email && contactRequired) {
      errors[`${prefix}.email`] = REQUIRED_MESSAGES['email'];
    }
    if (contactRequired && !form.phone().trim()) {
      errors[`${prefix}.phone`] = REQUIRED_MESSAGES['phone'];
    }
  }

  private checkBirthDate(field: string, text: string, errors: Record<string, string>): void {
    const parsed = parseDate(text);
    if (parsed === null) {
      errors[field] = REQUIRED_MESSAGES['birthDate'];
    } else if (parsed === 'invalid') {
      errors[field] = 'Ingresá una fecha válida (DD/MM/AAAA).';
    } else if (parsed > this.today) {
      errors[field] = 'La fecha de nacimiento no puede ser posterior a hoy.';
    }
  }

  // ---- Textos --------------------------------------------------------------

  protected meta(person: PersonResult): string {
    return personMeta(person);
  }

  protected memberLabel(memberNumber: number): string {
    return formatMemberNumber(memberNumber);
  }

  protected periodLabel(period: { year: number; month: number }): string {
    return `${monthName(period.month)} ${period.year}`;
  }

  /** Los socios de un grupo, para reconocerlo: `Sosa, Lucía (N° 1078) · Sosa, Julieta (N° 1290)`. */
  protected groupMembers(group: FamilyGroup): string {
    return group.members.length === 0
      ? 'Sin socios'
      : group.members
          .map((m) => `${formatPerson(m)} (${formatMemberNumber(m.memberNumber)})`)
          .join(' · ');
  }

  protected isSuggested(group: FamilyGroup): boolean {
    return this.suggestedGroups().some((g) => g.id === group.id);
  }

  /** Lo que se lista en el buscador de grupos: los resultados o, sin texto, las sugerencias. */
  protected readonly groupOptions = computed(() =>
    this.groupQuery().trim() ? this.groupResults() : this.suggestedGroups(),
  );

  protected holderLabel(holder: DocumentHolder): string {
    return formatPerson(holder);
  }

  protected setDocumentType(form: PersonForm, value: string): void {
    form.documentType.set(value as DocumentType);
  }

  // ---- 1. Persona: acciones ------------------------------------------------

  protected selectPerson(person: PersonResult): void {
    this.selectedPerson.set(person);
    this.personMode.set('selected');
    this.person.reset();
    this.personEmailMatch.set(null);
    this.alreadyMember.set(null);
    this.clearServerErrors('person');
    this.duplicateDocument.set(null);
    this.failure.set(null);
  }

  protected clearPerson(): void {
    this.selectedPerson.set(null);
    this.personMode.set('search');
    this.alreadyMember.set(null);
    this.clearServerErrors('person');
  }

  protected createPerson(): void {
    this.selectedPerson.set(null);
    this.person.reset();
    this.personMode.set('create');
    this.alreadyMember.set(null);
  }

  protected backToPersonSearch(): void {
    this.personMode.set('search');
    this.personEmailMatch.set(null);
    this.clearServerErrors('person');
    if (this.duplicateDocument()?.field.startsWith('person.')) {
      this.duplicateDocument.set(null);
    }
  }

  protected async checkEmail(target: 'person' | 'guardian'): Promise<void> {
    const form = target === 'person' ? this.person : this.guardian;
    const result = target === 'person' ? this.personEmailMatch : this.guardianEmailMatch;
    this.touch(`${target === 'person' ? 'person' : 'guardian.person'}.email`);
    const email = form.email().trim();
    if (!email || !EMAIL.test(email)) {
      result.set(null);
      return;
    }
    try {
      const matches = await this.api.findPeopleByEmail(email);
      // Puede haber cambiado mientras se buscaba.
      result.set(form.email().trim() === email ? (matches[0] ?? null) : result());
    } catch {
      result.set(null);
    }
  }

  /** «Seleccionar esta persona» desde el error de documento repetido. */
  protected async selectHolder(): Promise<void> {
    const duplicate = this.duplicateDocument();
    if (!duplicate) {
      return;
    }
    const isGuardian = duplicate.field.startsWith('guardian.');
    const form = isGuardian ? this.guardian : this.person;
    let found: PersonResult | undefined;
    try {
      found = (await this.api.searchPeople(form.documentNumber())).find(
        (p) => p.id === duplicate.holder.id,
      );
    } catch {
      found = undefined;
    }
    const holder: PersonResult = found ?? {
      id: duplicate.holder.id,
      firstName: duplicate.holder.firstName,
      lastName: duplicate.holder.lastName,
      documentType: form.documentType(),
      documentNumber: form.documentNumber().trim(),
      birthDate: null,
      email: null,
      phone: null,
      address: null,
      member: duplicate.holder.member ? { ...duplicate.holder.member, status: 'ACTIVE' } : null,
      isTeacher: false,
      isGuardian: false,
      thirdParty: null,
      isCollector: false,
      user: null,
    };
    this.duplicateDocument.set(null);
    if (isGuardian) {
      this.selectGuardian(holder);
    } else if (holder.member) {
      this.selectPerson(holder);
      this.alreadyMember.set({ ...holder.member });
    } else {
      this.selectPerson(holder);
    }
  }

  // ---- 2. Categoría: acciones ----------------------------------------------

  protected onCategory(value: string): void {
    this.categoryId.set(value ? Number(value) : null);
    this.edited('categoryId');
    this.periodProblem.set(null);
    if (this.category()?.chargesEnrollment && this.enrollmentFee() === null) {
      void this.loadEnrollmentFee();
    }
  }

  /** Solo dígitos: las letras y los símbolos no se aceptan. */
  protected onMemberNumber(field: HTMLInputElement): void {
    const digits = field.value.replace(/\D/g, '').slice(0, 9);
    field.value = digits;
    this.memberNumber.set(digits);
    this.edited('memberNumber');
  }

  // ---- 3. Responsable: acciones --------------------------------------------

  protected selectGuardian(person: PersonResult): void {
    this.selectedGuardian.set(person);
    this.guardianMode.set('selected');
    this.guardian.reset();
    this.guardianEmailMatch.set(null);
    this.guardianRequired.set(false);
    this.clearServerErrors('guardian');
    void this.loadSuggestedGroups(person.id);
  }

  protected clearGuardian(): void {
    this.selectedGuardian.set(null);
    this.guardianMode.set('search');
    this.clearServerErrors('guardian');
    this.dropSuggestions();
  }

  protected createGuardian(): void {
    this.selectedGuardian.set(null);
    this.guardian.reset();
    this.guardianMode.set('create');
    this.guardianRequired.set(false);
    this.dropSuggestions();
  }

  protected backToGuardianSearch(): void {
    this.guardianMode.set('search');
    this.guardianEmailMatch.set(null);
    this.clearServerErrors('guardian');
    if (this.duplicateDocument()?.field.startsWith('guardian.')) {
      this.duplicateDocument.set(null);
    }
  }

  /**
   * Sugerencia por responsable en común: los grupos de los otros socios de
   * este responsable. Si es uno solo y la secretaría todavía no eligió, queda
   * elegido; si son varios, elige ella.
   */
  private async loadSuggestedGroups(personId: number): Promise<void> {
    try {
      const groups = await this.api.familyGroupsOfGuardian(personId);
      if (this.selectedGuardian()?.id !== personId) {
        return;
      }
      this.suggestedGroups.set(groups);
      if (groups.length === 1 && !this.groupChosenByHand && this.groupMode() === 'search') {
        this.selectedGroup.set(groups[0]);
        this.groupMode.set('selected');
      }
    } catch {
      this.suggestedGroups.set([]);
    }
  }

  /** Sin responsable no hay sugerencia; un grupo que quedó solo por la sugerencia se suelta. */
  private dropSuggestions(): void {
    if (!this.groupChosenByHand && this.groupMode() === 'selected') {
      this.selectedGroup.set(null);
      this.groupMode.set('search');
    }
    this.suggestedGroups.set([]);
  }

  // ---- 4. Grupo: acciones --------------------------------------------------

  protected onGroupQuery(value: string): void {
    this.groupQuery.set(value);
    if (this.groupTimer) {
      clearTimeout(this.groupTimer);
    }
    const text = value.trim();
    if (!text) {
      this.lastGroupSearch++;
      this.groupStatus.set('idle');
      this.groupResults.set([]);
      return;
    }
    this.groupStatus.set('loading');
    this.groupTimer = setTimeout(() => void this.searchGroups(text), SEARCH_DELAY_MS);
  }

  private async searchGroups(text: string): Promise<void> {
    const id = ++this.lastGroupSearch;
    try {
      const groups = await this.api.searchFamilyGroups(text);
      if (id === this.lastGroupSearch) {
        this.groupResults.set(groups);
        this.groupStatus.set('ready');
      }
    } catch {
      if (id === this.lastGroupSearch) {
        this.groupStatus.set('error');
      }
    }
  }

  protected selectGroup(group: FamilyGroup): void {
    this.groupChosenByHand = true;
    this.selectedGroup.set(group);
    this.groupMode.set('selected');
    this.clearServerErrors('familyGroup');
  }

  protected clearGroup(): void {
    this.groupChosenByHand = true;
    this.selectedGroup.set(null);
    this.groupMode.set('search');
    this.clearServerErrors('familyGroup');
  }

  /** El nombre se propone con el apellido del socio, y se puede cambiar. */
  protected createGroup(): void {
    this.groupChosenByHand = true;
    this.selectedGroup.set(null);
    const lastName =
      this.personMode() === 'selected'
        ? (this.selectedPerson()?.lastName ?? '')
        : this.person.lastName().trim();
    this.groupName.set(lastName ? `Familia ${lastName}` : '');
    this.groupMode.set('create');
  }

  protected backToGroupSearch(): void {
    this.groupMode.set('search');
    this.clearServerErrors('familyGroup');
  }

  // ---- Confirmar -----------------------------------------------------------

  protected async submit(): Promise<void> {
    if (!this.canSubmit()) {
      return;
    }
    this.submitted.set(true);
    this.failure.set(null);
    if (Object.keys(this.clientErrors()).length > 0) {
      this.focusFirstError();
      return;
    }
    this.saving.set(true);
    try {
      this.created.set(await this.api.register(this.request()));
    } catch (error) {
      this.showError(error);
      this.focusFirstError();
    } finally {
      this.saving.set(false);
    }
  }

  private request(): MemberRequest {
    const minor = this.isMinor();
    let guardian: MemberRequest['guardian'] = null;
    if (minor && this.guardianMode() === 'selected') {
      guardian = {
        personId: this.selectedGuardian()!.id,
        person: null,
        relationship: this.relationship(),
      };
    } else if (minor && this.guardianMode() === 'create') {
      guardian = {
        personId: null,
        person: this.personData(this.guardian, false),
        relationship: this.relationship(),
      };
    }
    const group = this.groupMode();
    return {
      personId: this.personMode() === 'selected' ? this.selectedPerson()!.id : null,
      person:
        this.personMode() === 'create'
          ? this.personData(this.person, true)
          : this.selectedIncomplete()
            ? this.completion()
            : null,
      categoryId: this.categoryId(),
      joinedOn: parseDate(this.joinedOn()) as string,
      memberNumber: Number(this.memberNumber()),
      guardian,
      familyGroup:
        group === 'selected'
          ? { id: this.selectedGroup()!.id, name: null }
          : group === 'create'
            ? { id: null, name: this.groupName().trim() }
            : null,
    };
  }

  private personData(form: PersonForm, withAddress: boolean): PersonData {
    const text = (value: string) => value.trim() || null;
    return {
      firstName: text(form.firstName()),
      lastName: text(form.lastName()),
      documentType: form.documentType(),
      documentNumber: text(form.documentNumber()),
      birthDate: parseDate(form.birthDate()) as string | null,
      email: text(form.email()),
      phone: text(form.phone()),
      ...(withAddress ? { address: text(form.address()) } : {}),
    };
  }

  /** Solo los datos que le faltan a la persona elegida. */
  private completion(): PersonData {
    return {
      firstName: null,
      lastName: null,
      documentType: this.needsDocument() ? this.person.documentType() : null,
      documentNumber: this.needsDocument() ? this.person.documentNumber().trim() : null,
      birthDate: this.needsBirthDate() ? (parseDate(this.person.birthDate()) as string) : null,
      email: null,
      phone: null,
      address: null,
    };
  }

  private showError(error: unknown): void {
    const problem = asProblem(error);
    const details = problem?.details ?? {};
    switch (problem?.code) {
      case 'VALIDATION_ERROR': {
        const fields = (details['fields'] as string[] | undefined) ?? [];
        const errors: Record<string, string> = {};
        for (const field of fields) {
          errors[this.visibleField(field)] = 'Revisá este dato.';
        }
        this.serverErrors.set(errors);
        if (fields.length === 0) {
          this.failure.set('generic');
        }
        break;
      }
      case 'FUTURE_JOIN_DATE':
        this.serverErrors.set({ joinedOn: 'La fecha de alta no puede ser posterior a hoy.' });
        break;
      case 'GUARDIAN_REQUIRED':
        this.guardianRequired.set(true);
        break;
      case 'PERSON_ALREADY_MEMBER':
        this.alreadyMember.set(
          (details['member'] as { id: number; memberNumber: number; status: MemberStatus }) ?? null,
        );
        break;
      case 'CATEGORY_INACTIVE':
        this.serverErrors.set({ categoryId: 'Esta categoría se desactivó. Elegí otra.' });
        this.categoryId.set(null);
        void this.loadCategories();
        break;
      case 'DUPLICATE_VALUE':
        this.serverErrors.set({ memberNumber: 'Ya existe un socio con este número.' });
        break;
      case 'DUPLICATE_DOCUMENT': {
        const field =
          ((details['fields'] as string[] | undefined) ?? [])[0] ?? 'person.documentNumber';
        this.duplicateDocument.set({ field, holder: details['person'] as DocumentHolder });
        break;
      }
      case 'NO_OPEN_PERIOD':
        this.periodProblem.set({
          year: details['year'] as number,
          month: details['month'] as number,
        });
        break;
      case 'ENROLLMENT_NOT_CONFIGURED':
        this.enrollmentProblem.set(details['reason'] as EnrollmentProblem);
        break;
      case 'FORBIDDEN':
        this.failure.set('forbidden');
        break;
      default:
        this.failure.set('generic');
    }
  }

  /** Un campo que no está en pantalla se marca en el bloque que lo contiene. */
  private visibleField(field: string): string {
    if (field === 'personId') {
      return 'person';
    }
    if (field === 'guardian.personId') {
      return 'guardian';
    }
    return field;
  }

  private clearServerErrors(prefix: string): void {
    this.serverErrors.update((errors) =>
      Object.fromEntries(Object.entries(errors).filter(([key]) => !key.startsWith(prefix))),
    );
  }

  private focusFirstError(): void {
    setTimeout(() => {
      const target = this.host.nativeElement.querySelector<HTMLElement>(
        '[aria-invalid="true"], [data-error]',
      );
      target?.scrollIntoView?.({ block: 'center' });
      target?.focus?.();
    });
  }

  /** «Registrar otro socio»: la hoja vuelve a empezar, con un número nuevo. */
  protected startOver(): void {
    this.created.set(null);
    this.personMode.set('search');
    this.selectedPerson.set(null);
    this.person.reset();
    this.personEmailMatch.set(null);
    this.alreadyMember.set(null);
    this.categoryId.set(null);
    this.joinedOn.set(formatDate(this.today));
    this.memberNumber.set('');
    this.periodProblem.set(null);
    this.guardianMode.set('search');
    this.selectedGuardian.set(null);
    this.guardian.reset();
    this.guardianEmailMatch.set(null);
    this.relationship.set(RELATIONSHIPS[0]);
    this.groupMode.set('search');
    this.selectedGroup.set(null);
    this.groupName.set('');
    this.groupQuery.set('');
    this.groupResults.set([]);
    this.groupStatus.set('idle');
    this.suggestedGroups.set([]);
    this.groupChosenByHand = false;
    this.submitted.set(false);
    this.touched.set(new Set());
    this.serverErrors.set({});
    this.duplicateDocument.set(null);
    this.guardianRequired.set(false);
    this.failure.set(null);
    void this.loadNextNumber();
  }
}
