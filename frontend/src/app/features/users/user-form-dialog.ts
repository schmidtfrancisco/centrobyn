import {
  Component,
  OnDestroy,
  OnInit,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import {
  LucideCheck,
  LucideCircleX,
  LucideInfo,
  LucideLock,
  LucidePencil,
  LucidePlus,
  LucideSave,
  LucideSearch,
  LucideSearchX,
  LucideTriangleAlert,
  LucideUserPlus,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { UserRole } from '../../core/auth/auth.service';
import { FieldError } from '../../shared/field-error/field-error';
import { DocumentType, formatPerson } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import { NewPersonFields } from '../../shared/new-person-fields/new-person-fields';
import { MembersService, PersonResult } from '../members/members.service';
import { ROLE_LABELS, userPersonMeta } from './user-format';
import {
  ASSIGNABLE_ROLES,
  AssignableRole,
  CreateUserRequest,
  User,
  UsersService,
} from './users.service';

/** Espera después de la última tecla antes de buscar personas. */
export const PERSON_SEARCH_DELAY_MS = 250;

/** Quien ya usa el correo, según el 409 de la API. */
interface EmailHolder {
  id: number;
  firstName: string;
  lastName: string;
}

/** La persona a la que se le da usuario, como se muestra y para los avisos. */
interface ChosenPerson {
  name: string;
  meta: string;
  isCollector: boolean;
}

/**
 * Modal «Nuevo usuario» y «Editar usuario».
 *
 * Alta: se busca la persona entre todas las registradas (socias o no) o se
 * carga una nueva, que la API crea junto con el usuario. Quien ya tiene usuario
 * no se puede elegir. El correo de contacto de la persona se propone como correo
 * del usuario.
 *
 * Edición: solo el correo y los roles; los datos personales se editan en la persona.
 */
@Component({
  selector: 'app-user-form-dialog',
  imports: [
    Modal,
    FieldError,
    NewPersonFields,
    LucideCheck,
    LucideCircleX,
    LucideInfo,
    LucideLock,
    LucidePlus,
    LucideSave,
    LucideSearch,
    LucideSearchX,
    LucideTriangleAlert,
    LucideUserPlus,
    LucideX,
  ],
  templateUrl: './user-form-dialog.html',
})
export class UserFormDialog implements OnInit, OnDestroy {
  private readonly api = inject(UsersService);
  private readonly peopleApi = inject(MembersService);

  /** Usuario a editar; sin él, es un alta. */
  readonly user = input<User | null>(null);
  /** Quien usa la pantalla: no puede quitarse el rol de administrador. */
  readonly currentUserId = input.required<number>();

  readonly saved = output<User>();
  readonly closed = output<void>();

  protected readonly icons = { create: LucidePlus, edit: LucidePencil };
  protected readonly roleOptions = ASSIGNABLE_ROLES.map((role) => ({
    role,
    label: ROLE_LABELS[role],
  }));
  protected readonly formatPerson = formatPerson;
  protected readonly userPersonMeta = userPersonMeta;

  // ---- Persona (alta) ----------------------------------------------------

  protected readonly personMode = signal<'search' | 'new'>('search');
  protected readonly selected = signal<PersonResult | null>(null);
  protected readonly firstName = signal('');
  protected readonly lastName = signal('');
  protected readonly documentType = signal<DocumentType>('DNI');
  protected readonly documentNumber = signal('');

  protected readonly personQuery = signal('');
  protected readonly personResults = signal<PersonResult[]>([]);
  protected readonly personStatus = signal<'idle' | 'loading' | 'ready' | 'error'>('idle');
  private timer: ReturnType<typeof setTimeout> | null = null;
  private lastSearch = 0;

  // ---- Correo y roles ----------------------------------------------------

  protected readonly email = signal('');
  /** El correo de contacto de la persona elegida, propuesto como correo del usuario. */
  protected readonly suggestedEmail = signal<string | null>(null);
  protected readonly roles = signal<UserRole[]>([]);

  // ---- Estado ------------------------------------------------------------

  protected readonly saving = signal(false);
  protected readonly failed = signal(false);
  protected readonly emailInvalid = signal(false);
  /** El correo rechazado por repetido y quién lo usa: el aviso dura mientras no se cambie. */
  protected readonly emailTaken = signal<{ email: string; holder: EmailHolder } | null>(null);
  protected readonly personHasUser = signal(false);
  protected readonly documentTaken = signal<{ number: string; holder: EmailHolder } | null>(null);
  protected readonly nameMissing = signal({ firstName: false, lastName: false });

  protected readonly isEdit = computed(() => this.user() !== null);
  protected readonly isSelf = computed(() => this.user()?.id === this.currentUserId());

  protected readonly chosenPerson = computed<ChosenPerson | null>(() => {
    const user = this.user();
    if (user) {
      return {
        name: formatPerson(user.person),
        meta: userPersonMeta(user.person),
        isCollector: user.person.isCollector,
      };
    }
    const selected = this.selected();
    if (selected) {
      return {
        name: formatPerson(selected),
        meta: userPersonMeta(selected),
        isCollector: selected.isCollector,
      };
    }
    if (this.personMode() === 'new' && this.firstName().trim() && this.lastName().trim()) {
      return {
        name: formatPerson({
          firstName: this.firstName().trim(),
          lastName: this.lastName().trim(),
        }),
        meta: '',
        isCollector: false,
      };
    }
    return null;
  });

  protected readonly trimmedEmail = computed(() => this.email().trim());

  protected readonly emailError = computed<string | null>(() => {
    if (this.emailInvalid()) {
      return 'Revisá el correo: tiene que tener la forma nombre@correo.com.ar.';
    }
    return null;
  });

  protected readonly emailDuplicate = computed(() => {
    const taken = this.emailTaken();
    return taken && taken.email.toLowerCase() === this.trimmedEmail().toLowerCase()
      ? taken.holder
      : null;
  });

  protected readonly documentError = computed(() => {
    const taken = this.documentTaken();
    if (!taken || taken.number !== this.documentNumber().trim()) {
      return null;
    }
    return `Ya existe una persona con este documento: ${formatPerson(taken.holder)}. Buscala en lugar de crearla.`;
  });

  protected readonly emailIsSuggested = computed(
    () => this.suggestedEmail() !== null && this.trimmedEmail() === this.suggestedEmail(),
  );

  protected readonly rolesChanged = computed(() => {
    const user = this.user();
    return user !== null && !sameRoles(user.roles, this.roles());
  });

  protected readonly emailChanged = computed(() => {
    const user = this.user();
    return user !== null && this.trimmedEmail() !== user.email;
  });

  protected readonly collectorWarning = computed(() => {
    const person = this.chosenPerson();
    return this.roles().includes('COLLECTOR') && person !== null && !person.isCollector
      ? person
      : null;
  });

  private readonly hasPerson = computed(() =>
    this.personMode() === 'new'
      ? this.firstName().trim() !== '' && this.lastName().trim() !== ''
      : this.selected() !== null,
  );

  protected readonly canSubmit = computed(
    () =>
      !this.saving() &&
      this.trimmedEmail() !== '' &&
      this.roles().length > 0 &&
      this.emailDuplicate() === null &&
      (this.isEdit()
        ? this.rolesChanged() || this.emailChanged()
        : this.hasPerson() && !this.personHasUser() && this.documentError() === null),
  );

  ngOnInit(): void {
    const user = this.user();
    if (user) {
      this.email.set(user.email);
      this.roles.set([...user.roles]);
    }
  }

  // ---- Buscador de personas ----------------------------------------------

  protected onPersonQuery(value: string): void {
    this.personQuery.set(value);
    if (this.timer) {
      clearTimeout(this.timer);
    }
    const text = value.trim();
    if (!text) {
      this.lastSearch++;
      this.personStatus.set('idle');
      this.personResults.set([]);
      return;
    }
    this.personStatus.set('loading');
    this.timer = setTimeout(() => void this.searchPeople(text), PERSON_SEARCH_DELAY_MS);
  }

  private async searchPeople(text: string): Promise<void> {
    const id = ++this.lastSearch;
    try {
      const results = await this.peopleApi.searchPeople(text);
      if (id === this.lastSearch) {
        this.personResults.set(results);
        this.personStatus.set('ready');
      }
    } catch {
      if (id === this.lastSearch) {
        this.personStatus.set('error');
      }
    }
  }

  protected resultMeta(person: PersonResult): string {
    return userPersonMeta(person);
  }

  /** Quien ya tiene usuario, activo o desactivado, no se ofrece. */
  protected choosePerson(person: PersonResult): void {
    if (person.user) {
      return;
    }
    this.selected.set(person);
    this.personHasUser.set(false);
    this.resetPersonSearch();
    const contact = person.email?.trim() || null;
    // El correo de contacto se propone solo si todavía no se escribió otro.
    if (contact && (!this.trimmedEmail() || this.emailIsSuggested())) {
      this.email.set(contact);
      this.suggestedEmail.set(contact);
    } else if (this.emailIsSuggested()) {
      this.email.set('');
      this.suggestedEmail.set(null);
    }
  }

  protected changePerson(): void {
    this.selected.set(null);
    this.personHasUser.set(false);
    if (this.emailIsSuggested()) {
      this.email.set('');
    }
    this.suggestedEmail.set(null);
  }

  protected createPerson(): void {
    // Lo buscado suele ser el apellido: se usa para empezar la persona nueva.
    const query = this.personQuery().trim();
    if (query && !/\d/.test(query) && !this.lastName()) {
      this.lastName.set(query);
    }
    this.resetPersonSearch();
    this.selected.set(null);
    this.personMode.set('new');
  }

  protected backToSearch(): void {
    this.personMode.set('search');
    this.nameMissing.set({ firstName: false, lastName: false });
  }

  private resetPersonSearch(): void {
    if (this.timer) {
      clearTimeout(this.timer);
      this.timer = null;
    }
    this.lastSearch++;
    this.personQuery.set('');
    this.personResults.set([]);
    this.personStatus.set('idle');
  }

  // ---- Correo y roles ----------------------------------------------------

  protected onEmail(value: string): void {
    this.email.set(value);
    this.emailInvalid.set(false);
  }

  protected hasRole(role: UserRole): boolean {
    return this.roles().includes(role);
  }

  /** El administrador no puede quitarse su propio rol de administrador. */
  protected isLocked(role: AssignableRole): boolean {
    return this.isSelf() && role === 'ADMIN';
  }

  protected toggleRole(role: AssignableRole): void {
    if (this.isLocked(role)) {
      return;
    }
    this.roles.update((roles) =>
      roles.includes(role) ? roles.filter((r) => r !== role) : sortRoles([...roles, role]),
    );
  }

  // ---- Confirmar ---------------------------------------------------------

  protected async submit(event: Event): Promise<void> {
    event.preventDefault();
    if (!this.canSubmit()) {
      return;
    }
    this.saving.set(true);
    this.failed.set(false);
    try {
      const user = this.user();
      const saved = user
        ? await this.api.update(user.id, { email: this.trimmedEmail(), roles: this.roles() })
        : await this.api.create(this.createRequest());
      this.saved.emit(saved);
    } catch (error) {
      this.showError(error);
    } finally {
      this.saving.set(false);
    }
  }

  private createRequest(): CreateUserRequest {
    const roles = this.roles() as AssignableRole[];
    if (this.personMode() === 'new') {
      return {
        personId: null,
        person: {
          firstName: this.firstName().trim(),
          lastName: this.lastName().trim(),
          documentType: this.documentNumber().trim() ? this.documentType() : null,
          documentNumber: this.documentNumber().trim() || null,
        },
        email: this.trimmedEmail(),
        roles,
      };
    }
    return { personId: this.selected()!.id, person: null, email: this.trimmedEmail(), roles };
  }

  private showError(error: unknown): void {
    const problem = asProblem(error);
    const details = problem?.details ?? {};
    switch (problem?.code) {
      case 'DUPLICATE_EMAIL':
        if (details['user']) {
          this.emailTaken.set({
            email: this.trimmedEmail(),
            holder: details['user'] as EmailHolder,
          });
        } else {
          this.failed.set(true);
        }
        break;
      case 'PERSON_ALREADY_HAS_USER':
        this.personHasUser.set(true);
        break;
      case 'DUPLICATE_DOCUMENT':
        this.documentTaken.set({
          number: this.documentNumber().trim(),
          holder: details['person'] as EmailHolder,
        });
        break;
      case 'VALIDATION_ERROR': {
        const fields = (details['fields'] as string[] | undefined) ?? [];
        this.emailInvalid.set(fields.includes('email'));
        this.nameMissing.set({
          firstName: fields.includes('person.firstName'),
          lastName: fields.includes('person.lastName'),
        });
        const known = ['email', 'person.firstName', 'person.lastName'];
        this.failed.set(fields.length === 0 || fields.some((f) => !known.includes(f)));
        break;
      }
      default:
        this.failed.set(true);
    }
  }

  ngOnDestroy(): void {
    if (this.timer) {
      clearTimeout(this.timer);
    }
  }
}

/** Roles en el orden en que se ofrecen (el del enum de la API). */
function sortRoles(roles: UserRole[]): UserRole[] {
  const order: UserRole[] = [
    'ADMIN',
    'STAFF',
    'GATEKEEPER',
    'TEACHER',
    'MEMBER',
    'ACCOUNTANT',
    'COLLECTOR',
  ];
  return [...roles].sort((a, b) => order.indexOf(a) - order.indexOf(b));
}

function sameRoles(a: UserRole[], b: UserRole[]): boolean {
  return a.length === b.length && a.every((role) => b.includes(role));
}
