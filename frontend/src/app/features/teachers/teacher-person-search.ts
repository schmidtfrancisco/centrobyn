import { Component, OnDestroy, inject, output, signal } from '@angular/core';
import {
  LucideCheck,
  LucideCircleX,
  LucideSearch,
  LucideSearchX,
  LucideUserPlus,
} from '@lucide/angular';
import { formatPerson } from '../../shared/format/person';
import { MembersService, PersonResult } from '../members/members.service';
import { PersonBadges, personDocument } from './person-badges';

/** Espera después de la última tecla antes de buscar. */
export const PERSON_SEARCH_DELAY_MS = 250;

/**
 * Buscador de la persona que va a ser profesor. Va contra todas las personas,
 * no contra los socios: encuentra también a los responsables y a los terceros.
 * Quien ya es profesor, activo o inactivo, aparece sin poder elegirse.
 */
@Component({
  selector: 'app-teacher-person-search',
  imports: [PersonBadges, LucideCheck, LucideCircleX, LucideSearch, LucideSearchX, LucideUserPlus],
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
        id="np-buscar"
        type="text"
        autocomplete="off"
        aria-label="Buscar persona"
        placeholder="Buscar persona por nombre o DNI…"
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
            @for (person of results(); track person.id) {
              <li
                class="flex items-center justify-between gap-4 border-b px-4 py-3 last:border-b-0"
                [class]="person.isTeacher ? 'cursor-not-allowed opacity-50' : ''"
                [attr.aria-disabled]="person.isTeacher ? true : null"
              >
                <div class="flex min-w-0 flex-col gap-1">
                  <div class="text-sm font-semibold wrap-anywhere">{{ formatPerson(person) }}</div>
                  <div class="text-xs text-neutral-500 tabular-nums">
                    {{ personDocument(person) }}
                  </div>
                  @if (person.isTeacher) {
                    <div class="mt-1 flex flex-wrap gap-1.5">
                      <span
                        class="inline-flex h-[22px] items-center gap-1 rounded-md border border-danger-border bg-danger-bg px-1.5 text-xs font-semibold whitespace-nowrap text-danger"
                      >
                        <svg lucideCircleX [size]="14" aria-hidden="true"></svg>
                        Ya es profesor
                      </span>
                    </div>
                  } @else {
                    <app-person-badges [person]="person" />
                  }
                </div>
                @if (!person.isTeacher) {
                  <button
                    type="button"
                    [class]="linkButton"
                    [attr.aria-label]="'Seleccionar a ' + formatPerson(person)"
                    (click)="selected.emit(person)"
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
export class TeacherPersonSearch implements OnDestroy {
  private readonly api = inject(MembersService);

  readonly selected = output<PersonResult>();
  readonly create = output<void>();

  protected readonly formatPerson = formatPerson;
  protected readonly personDocument = personDocument;
  protected readonly linkButton =
    'inline-flex flex-none cursor-pointer items-center gap-1.5 self-start text-sm font-semibold whitespace-nowrap text-neutral-900 hover:underline hover:underline-offset-2 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900';

  protected readonly query = signal('');
  protected readonly results = signal<PersonResult[]>([]);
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
    this.timer = setTimeout(() => void this.search(text), PERSON_SEARCH_DELAY_MS);
  }

  private async search(text: string): Promise<void> {
    const id = ++this.lastSearch;
    try {
      const results = await this.api.searchPeople(text);
      if (id === this.lastSearch) {
        this.results.set(results);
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
