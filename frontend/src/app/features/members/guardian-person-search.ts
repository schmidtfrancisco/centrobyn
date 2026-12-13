import { Component, OnDestroy, inject, input, output, signal } from '@angular/core';
import {
  LucideBriefcase,
  LucideCheck,
  LucideCircleX,
  LucideGraduationCap,
  LucideSearch,
  LucideSearchX,
  LucideShieldUser,
  LucideUserPlus,
  LucideUserRound,
} from '@lucide/angular';
import { ageOn, todayIso } from '../../shared/format/date';
import { formatDocument, formatPerson } from '../../shared/format/person';
import { MembersService, PersonResult } from './members.service';

/** Espera después de la última tecla antes de buscar. */
export const GUARDIAN_SEARCH_DELAY_MS = 250;

/** Edad a partir de la cual alguien puede ser responsable. */
export const ADULT_AGE = 18;

/** Por qué una persona no puede ser responsable de este socio; `null` si puede. */
export type Ineligibility = 'self' | 'already' | 'minor';

export const INELIGIBILITY_LABELS: Record<Ineligibility, string> = {
  self: 'Es el socio',
  already: 'Ya es responsable',
  minor: 'Menor de edad',
};

/** Documento de una persona del buscador, o que no lo tiene: `DNI 29.105.882`. */
export function resultDocument(person: PersonResult): string {
  return person.documentNumber
    ? formatDocument(person.documentType, person.documentNumber)
    : 'Sin documento';
}

/**
 * Si la persona no puede ser responsable de este socio: es el propio socio,
 * ya es su responsable o es menor de edad hoy. Sin fecha de nacimiento se
 * puede elegir: la fecha se completa al vincularla.
 */
export function ineligibility(
  person: PersonResult,
  memberPersonId: number,
  guardianPersonIds: readonly number[],
): Ineligibility | null {
  if (person.id === memberPersonId) {
    return 'self';
  }
  if (guardianPersonIds.includes(person.id)) {
    return 'already';
  }
  if (person.birthDate && ageOn(person.birthDate, todayIso()) < ADULT_AGE) {
    return 'minor';
  }
  return null;
}

/** Los roles de una persona del buscador, como insignias grises. */
@Component({
  selector: 'app-guardian-person-roles',
  imports: [LucideBriefcase, LucideCircleX, LucideGraduationCap, LucideShieldUser, LucideUserRound],
  host: { class: 'contents' },
  template: `
    @let p = person();
    @if (p.member?.status === 'ACTIVE' || p.isGuardian || p.isTeacher || p.thirdParty || reason()) {
      <div class="mt-1 flex flex-wrap gap-1.5">
        @if (p.member?.status === 'ACTIVE') {
          <span [class]="badge">
            <svg lucideUserRound [size]="14" aria-hidden="true"></svg>
            Socio
          </span>
        }
        @if (p.isGuardian) {
          <span [class]="badge">
            <svg lucideShieldUser [size]="14" aria-hidden="true"></svg>
            Responsable
          </span>
        }
        @if (p.isTeacher) {
          <span [class]="badge">
            <svg lucideGraduationCap [size]="14" aria-hidden="true"></svg>
            Profesor
          </span>
        }
        @if (p.thirdParty) {
          <span [class]="badge">
            <svg lucideBriefcase [size]="14" aria-hidden="true"></svg>
            Tercero
          </span>
        }
        @if (reason(); as reason) {
          <span
            class="inline-flex h-[22px] items-center gap-1 rounded-md border border-danger-border bg-danger-bg px-1.5 text-xs font-semibold whitespace-nowrap text-danger"
          >
            <svg lucideCircleX [size]="14" aria-hidden="true"></svg>
            {{ labels[reason] }}
          </span>
        }
      </div>
    }
  `,
})
export class GuardianPersonRoles {
  readonly person = input.required<PersonResult>();
  readonly reason = input<Ineligibility | null>(null);

  protected readonly labels = INELIGIBILITY_LABELS;
  protected readonly badge =
    'inline-flex h-[22px] items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-1.5 text-xs font-semibold whitespace-nowrap text-neutral-600';
}

/**
 * Buscador de la persona que va a ser responsable. Va contra todas las
 * personas, no contra los roles: encuentra socios, profesores, terceros y
 * responsables de otros socios. Las que no pueden serlo aparecen atenuadas y
 * sin «Seleccionar».
 */
@Component({
  selector: 'app-guardian-person-search',
  imports: [GuardianPersonRoles, LucideCheck, LucideSearch, LucideSearchX, LucideUserPlus],
  host: { class: 'flex flex-col gap-3' },
  template: `
    <div class="relative">
      <svg
        lucideSearch
        [size]="16"
        aria-hidden="true"
        class="pointer-events-none absolute top-3 left-3 text-neutral-500"
      ></svg>
      <input
        #searchInput
        id="rg-buscar"
        type="text"
        autocomplete="off"
        aria-label="Buscar persona"
        placeholder="Buscar por nombre, apellido o documento…"
        class="h-10 w-full rounded-md border border-neutral-200 bg-white pr-3 pl-9 text-sm outline-none placeholder:text-neutral-400 hover:border-neutral-300 focus:border-neutral-900"
        [value]="query()"
        (input)="onQuery(searchInput.value)"
      />
    </div>

    @switch (status()) {
      @case ('loading') {
        <div role="status" class="flex items-center gap-2 text-sm text-neutral-500">
          <span
            class="inline-block size-3.5 animate-spin rounded-full border-2 border-neutral-300 border-t-neutral-900"
            aria-hidden="true"
          ></span>
          Buscando…
        </div>
      }
      @case ('error') {
        <p role="alert" class="text-sm text-danger">
          No pudimos buscar personas. Probá de nuevo en unos minutos.
        </p>
      }
      @case ('ready') {
        @if (results().length === 0) {
          <div
            class="flex items-center justify-center gap-2 rounded-md border bg-white px-4 py-6 text-sm text-neutral-500"
          >
            <svg lucideSearchX [size]="16" aria-hidden="true"></svg>
            No se encontraron personas
          </div>
        } @else {
          <ul
            aria-label="Personas encontradas"
            class="flex max-h-72 flex-col overflow-y-auto rounded-md border bg-white"
          >
            @for (item of results(); track item.person.id) {
              <li
                class="flex items-center justify-between gap-4 border-b px-4 py-3 last:border-b-0"
                [class]="item.reason ? 'cursor-not-allowed opacity-50' : ''"
                [attr.aria-disabled]="item.reason ? true : null"
              >
                <div class="flex min-w-0 flex-col gap-1">
                  <div class="text-sm font-semibold wrap-anywhere">
                    {{ formatPerson(item.person) }}
                  </div>
                  <div class="text-xs text-neutral-500 tabular-nums">
                    {{ resultDocument(item.person) }}
                  </div>
                  <app-guardian-person-roles [person]="item.person" [reason]="item.reason" />
                </div>
                @if (!item.reason) {
                  <button
                    type="button"
                    [class]="linkButton"
                    [attr.aria-label]="'Seleccionar a ' + formatPerson(item.person)"
                    (click)="selected.emit(item.person)"
                  >
                    <svg lucideCheck [size]="16" aria-hidden="true"></svg>
                    Seleccionar
                  </button>
                }
              </li>
            }
          </ul>
        }
      }
    }

    <button type="button" [class]="linkButton + ' mt-1'" (click)="create.emit()">
      <svg lucideUserPlus [size]="16" aria-hidden="true"></svg>
      Crear persona nueva
    </button>
  `,
})
export class GuardianPersonSearch implements OnDestroy {
  private readonly api = inject(MembersService);

  /** La persona del socio: no puede ser su propio responsable. */
  readonly memberPersonId = input.required<number>();
  /** Las personas que ya son responsables del socio. */
  readonly guardianPersonIds = input.required<readonly number[]>();

  readonly selected = output<PersonResult>();
  readonly create = output<void>();

  protected readonly formatPerson = formatPerson;
  protected readonly resultDocument = resultDocument;
  protected readonly linkButton =
    'inline-flex flex-none cursor-pointer items-center gap-1.5 self-start text-sm font-semibold whitespace-nowrap text-neutral-900 hover:underline hover:underline-offset-2 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900';

  protected readonly query = signal('');
  protected readonly results = signal<{ person: PersonResult; reason: Ineligibility | null }[]>([]);
  protected readonly status = signal<'idle' | 'loading' | 'ready' | 'error'>('idle');

  private timer: ReturnType<typeof setTimeout> | null = null;
  /** Solo vale la respuesta de la última búsqueda. */
  private lastSearch = 0;

  protected onQuery(value: string): void {
    this.query.set(value);
    if (this.timer) {
      clearTimeout(this.timer);
    }
    const text = value.trim();
    if (!text) {
      this.lastSearch++;
      this.status.set('idle');
      this.results.set([]);
      return;
    }
    this.status.set('loading');
    this.timer = setTimeout(() => void this.search(text), GUARDIAN_SEARCH_DELAY_MS);
  }

  private async search(text: string): Promise<void> {
    const id = ++this.lastSearch;
    try {
      const people = await this.api.searchPeople(text);
      if (id === this.lastSearch) {
        this.results.set(
          people.map((person) => ({
            person,
            reason: ineligibility(person, this.memberPersonId(), this.guardianPersonIds()),
          })),
        );
        this.status.set('ready');
      }
    } catch {
      if (id === this.lastSearch) {
        this.status.set('error');
      }
    }
  }

  ngOnDestroy(): void {
    if (this.timer) {
      clearTimeout(this.timer);
    }
  }
}
