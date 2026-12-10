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
  LucideGraduationCap,
  LucideInfo,
  LucidePencil,
  LucideRefreshCw,
  LucideSave,
  LucideUserPlus,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { DateField } from '../../shared/date-field/date-field';
import { FieldError } from '../../shared/field-error/field-error';
import { formatDate, parseDate, todayIso } from '../../shared/format/date';
import {
  DOCUMENT_TYPE_LABELS,
  DocumentType,
  formatDocument,
  formatPerson,
} from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import { MembersService, PersonData, PersonResult } from '../members/members.service';
import { PersonBadges, personDocument } from './person-badges';
import { TeacherPersonSearch } from './teacher-person-search';
import { OTHER_ROLE_LABELS } from './other-roles';
import { TeacherProfile, TeachersService } from './teachers.service';

const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;
const INVALID_DATE = 'Ingresá una fecha válida (DD/MM/AAAA).';
export const FUTURE_HIRE_DATE = 'La fecha de ingreso no puede ser posterior a hoy.';

/** Mensaje de dato faltante de cada campo de la persona. */
const REQUIRED_MESSAGES: Record<string, string> = {
  firstName: 'Ingresá el nombre.',
  lastName: 'Ingresá el apellido.',
  documentNumber: 'Ingresá el número de documento.',
  birthDate: 'Ingresá la fecha de nacimiento.',
};

/** Sin puntos ni espacios y en mayúsculas, como lo guarda el servidor. */
function normalizeDocument(value: string): string {
  return value.replace(/[.\s]/g, '').toUpperCase();
}

/** Quien ya tiene el documento cargado: el resultado del buscador o el detalle del 409. */
interface DocumentHolder {
  id: number;
  firstName: string;
  lastName: string;
  /** La persona completa, si se la encontró con el buscador. */
  person: PersonResult | null;
}

type Mode = 'search' | 'selected' | 'create';

/**
 * Modal «Nuevo profesor» y «Editar profesor» (US-25). El alta elige una
 * persona ya cargada, de cualquier rol, o crea una nueva en la misma
 * operación. La edición corrige los datos de la persona, que cambian en todos
 * sus roles, y los del profesor.
 */
@Component({
  selector: 'app-teacher-form-dialog',
  imports: [
    NgTemplateOutlet,
    DateField,
    FieldError,
    Modal,
    PersonBadges,
    TeacherPersonSearch,
    LucideArrowLeft,
    LucideCheck,
    LucideChevronDown,
    LucideCircleX,
    LucideInfo,
    LucideRefreshCw,
    LucideSave,
    LucideUserPlus,
    LucideX,
  ],
  templateUrl: './teacher-form-dialog.html',
})
export class TeacherFormDialog implements OnInit {
  private readonly api = inject(TeachersService);
  private readonly peopleApi = inject(MembersService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  /** El profesor a editar; sin él, es un alta. */
  readonly teacher = input<TeacherProfile | null>(null);

  readonly saved = output<TeacherProfile>();
  readonly closed = output<void>();

  protected readonly today = todayIso();
  protected readonly icons = { create: LucideGraduationCap, edit: LucidePencil };
  protected readonly documentTypes = Object.entries(DOCUMENT_TYPE_LABELS) as [
    DocumentType,
    string,
  ][];
  protected readonly formatPerson = formatPerson;
  protected readonly personDocument = personDocument;

  protected readonly inputClass =
    'h-10 w-full rounded-md border bg-white px-3 text-sm outline-none';
  protected readonly linkButton =
    'inline-flex flex-none cursor-pointer items-center gap-1.5 self-start text-sm font-semibold whitespace-nowrap text-neutral-900 hover:underline hover:underline-offset-2 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900';

  protected readonly isEdit = computed(() => this.teacher() !== null);
  /** Los otros roles del aviso, cada uno con lo que lo separa del anterior: `socio, tercero y cobrador.` */
  protected readonly rolesNotice = computed(() => {
    const roles = this.teacher()?.otherRoles ?? [];
    return roles.map((role, index) => ({
      role: OTHER_ROLE_LABELS[role],
      before: index === 0 ? '' : index === roles.length - 1 ? ' y ' : ', ',
      after: index === roles.length - 1 ? '.' : '',
    }));
  });

  // ---- Persona -----------------------------------------------------------

  /** En la edición siempre se cargan los datos: es como crear, con la persona ya elegida. */
  protected readonly mode = signal<Mode>('search');
  protected readonly selected = signal<PersonResult | null>(null);
  protected readonly alreadyTeacher = signal(false);

  protected readonly firstName = signal('');
  protected readonly lastName = signal('');
  protected readonly documentType = signal<DocumentType>('DNI');
  protected readonly documentNumber = signal('');
  protected readonly birthDate = signal('');
  protected readonly email = signal('');
  protected readonly phone = signal('');
  protected readonly address = signal('');

  // ---- Profesor ----------------------------------------------------------

  protected readonly hiredOn = signal('');
  protected readonly notes = signal('');

  // ---- Estado ------------------------------------------------------------

  private readonly touched = signal<ReadonlySet<string>>(new Set());
  /** Lo que rechazó el servidor, por campo del pedido; se borra al editar el campo. */
  private readonly serverErrors = signal<Readonly<Record<string, string>>>({});
  protected readonly duplicate = signal<DocumentHolder | null>(null);
  protected readonly failure = signal<'generic' | 'forbidden' | 'not-found' | null>(null);
  protected readonly saving = signal(false);
  /** Solo vale la última verificación de documento. */
  private lastDocumentCheck = 0;

  /** Los datos de la persona se cargan: persona nueva, o la del profesor que se edita. */
  protected readonly editsPerson = computed(() => this.isEdit() || this.mode() === 'create');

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
      };
      for (const [key, value] of Object.entries(values)) {
        if (!value.trim()) {
          errors[`person.${key}`] = REQUIRED_MESSAGES[key];
        }
      }
      const birth = parseDate(this.birthDate());
      if (birth === null) {
        errors['person.birthDate'] = REQUIRED_MESSAGES['birthDate'];
      } else if (birth === 'invalid') {
        errors['person.birthDate'] = INVALID_DATE;
      } else if (birth > this.today) {
        errors['person.birthDate'] = 'La fecha de nacimiento no puede ser posterior a hoy.';
      }
      const email = this.email().trim();
      if (email && !EMAIL.test(email)) {
        errors['person.email'] = 'Ingresá un email válido.';
      }
    }
    const hired = parseDate(this.hiredOn());
    if (hired === 'invalid') {
      errors['hiredOn'] = INVALID_DATE;
    } else if (hired !== null && hired > this.today) {
      errors['hiredOn'] = FUTURE_HIRE_DATE;
    }
    return errors;
  });

  protected readonly canSubmit = computed(
    () =>
      !this.saving() &&
      Object.keys(this.clientErrors()).length === 0 &&
      Object.keys(this.serverErrors()).length === 0 &&
      this.duplicate() === null &&
      !this.alreadyTeacher(),
  );

  ngOnInit(): void {
    const teacher = this.teacher();
    if (teacher) {
      const person = teacher.person;
      this.firstName.set(person.firstName);
      this.lastName.set(person.lastName);
      this.documentType.set(person.documentType ?? 'DNI');
      this.documentNumber.set(person.documentNumber ?? '');
      this.birthDate.set(person.birthDate ? formatDate(person.birthDate) : '');
      this.email.set(person.email ?? '');
      this.phone.set(person.phone ?? '');
      this.address.set(person.address ?? '');
      this.hiredOn.set(teacher.hiredOn ? formatDate(teacher.hiredOn) : '');
      this.notes.set(teacher.notes ?? '');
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

  // ---- Persona: acciones -------------------------------------------------

  protected select(person: PersonResult): void {
    this.selected.set(person);
    this.mode.set('selected');
    this.alreadyTeacher.set(person.isTeacher);
    this.duplicate.set(null);
    this.failure.set(null);
    this.clearPersonErrors();
  }

  protected change(): void {
    this.selected.set(null);
    this.mode.set('search');
    this.alreadyTeacher.set(false);
    this.failure.set(null);
  }

  protected createPerson(): void {
    this.selected.set(null);
    this.alreadyTeacher.set(false);
    this.mode.set('create');
    this.failure.set(null);
  }

  protected backToSearch(): void {
    this.mode.set('search');
    this.duplicate.set(null);
    this.failure.set(null);
    this.clearPersonErrors();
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
      const self = this.teacher()?.person.id ?? null;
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

  /** «Usar esta persona»: la que ya tiene el documento pasa a ser la elegida. */
  protected async useHolder(): Promise<void> {
    const holder = this.duplicate();
    if (!holder) {
      return;
    }
    let person = holder.person;
    if (!person) {
      try {
        person =
          (await this.peopleApi.searchPeople(normalizeDocument(this.documentNumber()))).find(
            (p) => p.id === holder.id,
          ) ?? null;
      } catch {
        person = null;
      }
    }
    this.select(
      person ?? {
        id: holder.id,
        firstName: holder.firstName,
        lastName: holder.lastName,
        documentType: this.documentType(),
        documentNumber: normalizeDocument(this.documentNumber()),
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
      },
    );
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
      const teacher = this.teacher();
      const saved = teacher
        ? await this.api.update(teacher.id, {
            person: this.personData(),
            hiredOn: this.hiredOnIso(),
            notes: this.notes().trim() || null,
          })
        : await this.api.create({
            personId: this.mode() === 'selected' ? this.selected()!.id : null,
            person: this.mode() === 'create' ? this.personData() : null,
            hiredOn: this.hiredOnIso(),
            notes: this.notes().trim() || null,
          });
      this.saved.emit(saved);
    } catch (error) {
      this.showError(error);
      this.focusFirstError();
    } finally {
      this.saving.set(false);
    }
  }

  private hiredOnIso(): string | null {
    return parseDate(this.hiredOn()) as string | null;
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

  private showError(error: unknown): void {
    const problem = asProblem(error);
    const details = problem?.details ?? {};
    switch (problem?.code) {
      case 'VALIDATION_ERROR': {
        // Los datos de la persona y la fecha se marcan en su campo; la persona elegida, en el aviso general.
        const fields = (details['fields'] as string[] | undefined) ?? [];
        const visible = fields.filter((f) => f.startsWith('person.') || f === 'hiredOn');
        this.serverErrors.set(Object.fromEntries(visible.map((f) => [f, 'Revisá este dato.'])));
        if (visible.length < fields.length || fields.length === 0) {
          this.failure.set('generic');
        }
        break;
      }
      case 'FUTURE_HIRE_DATE':
        this.serverErrors.set({ hiredOn: FUTURE_HIRE_DATE });
        break;
      case 'PERSON_ALREADY_TEACHER':
        this.alreadyTeacher.set(true);
        break;
      case 'DUPLICATE_DOCUMENT': {
        const holder = details['person'] as Omit<DocumentHolder, 'person'> | undefined;
        this.duplicate.set(
          holder
            ? { ...holder, person: null }
            : { id: 0, firstName: '', lastName: '', person: null },
        );
        break;
      }
      case 'TEACHER_NOT_FOUND':
        this.failure.set('not-found');
        break;
      case 'FORBIDDEN':
        this.failure.set('forbidden');
        break;
      default:
        this.failure.set('generic');
    }
  }

  private clearPersonErrors(): void {
    this.serverErrors.update((errors) =>
      Object.fromEntries(Object.entries(errors).filter(([key]) => !key.startsWith('person'))),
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
