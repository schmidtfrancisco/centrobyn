import { Component, OnDestroy, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  LucideBriefcase,
  LucideBuilding2,
  LucideCheck,
  LucideCircleCheck,
  LucideExternalLink,
  LucidePlus,
  LucidePower,
  LucideSearch,
  LucideSearchX,
} from '@lucide/angular';
import { formatPerson } from '../../shared/format/person';
import { MembersService, PersonResult } from './members.service';
import { personMeta } from './person-meta';

/** Espera después de la última tecla antes de buscar. */
export const SEARCH_DELAY_MS = 250;

/**
 * Buscador de personas del alta: va contra `people`, no contra los roles.
 * En modo `member` (la persona que va a ser socia), quien ya es socio, activo o
 * dado de baja, aparece sin poder elegirse. En modo `guardian` se puede elegir
 * a cualquiera.
 */
@Component({
  selector: 'app-person-search',
  imports: [
    RouterLink,
    LucideBriefcase,
    LucideBuilding2,
    LucideCheck,
    LucideCircleCheck,
    LucideExternalLink,
    LucidePlus,
    LucidePower,
    LucideSearch,
    LucideSearchX,
  ],
  host: { class: 'flex flex-col gap-4' },
  template: `
    <div class="flex min-w-0 flex-col gap-1.5">
      <label class="field-label" [for]="inputId()">{{ label() }}</label>
      <div class="relative">
        <svg
          lucideSearch
          [size]="16"
          aria-hidden="true"
          class="pointer-events-none absolute top-3 left-3 text-neutral-500"
        ></svg>
        <input
          #searchInput
          type="text"
          autocomplete="off"
          placeholder="Buscar por documento o nombre…"
          class="h-10 w-full rounded-md border bg-white pr-3 pl-9 text-sm outline-none"
          [class]="
            invalid()
              ? 'border-danger'
              : 'border-neutral-200 hover:border-neutral-300 focus:border-neutral-900'
          "
          [id]="inputId()"
          [value]="query()"
          (input)="onQuery(searchInput.value)"
        />
      </div>
      <ng-content />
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
            class="flex flex-col items-center gap-2 rounded-lg border bg-white px-4 py-6 text-center"
          >
            <div class="flex items-center gap-2 text-sm text-neutral-500">
              <svg lucideSearchX [size]="16" aria-hidden="true"></svg>
              <span>No se encontraron personas</span>
            </div>
            <button type="button" [class]="linkButton" (click)="create.emit()">
              <svg lucidePlus [size]="16" aria-hidden="true"></svg>
              Crear persona nueva
            </button>
          </div>
        } @else {
          <ul
            [attr.aria-label]="'Personas encontradas'"
            class="flex flex-col overflow-hidden rounded-lg border bg-white"
          >
            @for (person of results(); track person.id) {
              @let blocked = mode() === 'member' && person.member !== null;
              <li class="border-b last:border-b-0">
                @if (blocked) {
                  <div class="flex items-center justify-between gap-4 bg-neutral-50 px-4 py-3">
                    <div class="flex min-w-0 flex-col gap-0.5">
                      <div class="flex flex-wrap items-center gap-2">
                        <span class="text-sm font-semibold text-neutral-400">{{
                          name(person)
                        }}</span>
                        @if (person.member!.status === 'ACTIVE') {
                          <span [class]="neutralBadge">
                            <svg lucideCircleCheck [size]="14" aria-hidden="true"></svg>
                            Ya es socio
                          </span>
                        } @else {
                          <span [class]="neutralBadge">
                            <svg lucidePower [size]="14" aria-hidden="true"></svg>
                            Socio dado de baja
                          </span>
                        }
                      </div>
                      <div class="text-xs text-neutral-400">{{ meta(person) }}</div>
                      @if (person.member!.status === 'INACTIVE') {
                        <div class="help-text">
                          Para volver a darlo de alta, reactivalo desde su ficha.
                        </div>
                      }
                    </div>
                    <a [routerLink]="['/socios', person.member!.id]" [class]="linkButton">
                      <svg lucideExternalLink [size]="16" aria-hidden="true"></svg>
                      Ver ficha
                    </a>
                  </div>
                } @else {
                  <button
                    type="button"
                    class="flex w-full cursor-pointer items-center justify-between gap-4 bg-white px-4 py-3 text-left hover:bg-neutral-100 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900"
                    (click)="selected.emit(person)"
                  >
                    <div class="flex min-w-0 flex-col gap-0.5">
                      <div class="flex flex-wrap items-center gap-2">
                        <span class="text-sm font-semibold">{{ name(person) }}</span>
                        @if (person.member) {
                          <span [class]="neutralBadge">
                            <svg lucideCircleCheck [size]="14" aria-hidden="true"></svg>
                            Socio
                          </span>
                        }
                        @if (person.isTeacher) {
                          <span [class]="neutralBadge">
                            <svg lucideBriefcase [size]="14" aria-hidden="true"></svg>
                            Profesor
                          </span>
                        }
                        @if (person.thirdParty) {
                          <span [class]="neutralBadge">
                            <svg lucideBuilding2 [size]="14" aria-hidden="true"></svg>
                            Tercero
                          </span>
                        }
                      </div>
                      <div class="text-xs text-neutral-500">{{ meta(person) }}</div>
                    </div>
                    <span
                      class="inline-flex items-center gap-1.5 text-sm font-semibold whitespace-nowrap"
                    >
                      <svg lucideCheck [size]="16" aria-hidden="true"></svg>
                      Seleccionar
                    </span>
                  </button>
                }
              </li>
            }
          </ul>
          <div class="flex">
            <button type="button" [class]="linkButton" (click)="create.emit()">
              <svg lucidePlus [size]="16" aria-hidden="true"></svg>
              Crear persona nueva
            </button>
          </div>
        }
      }
      @default {
        <div class="flex">
          <button type="button" [class]="linkButton" (click)="create.emit()">
            <svg lucidePlus [size]="16" aria-hidden="true"></svg>
            Crear persona nueva
          </button>
        </div>
      }
    }
  `,
})
export class PersonSearch implements OnDestroy {
  private readonly api = inject(MembersService);

  readonly inputId = input.required<string>();
  readonly label = input('Persona');
  readonly mode = input<'member' | 'guardian'>('member');
  readonly invalid = input(false);

  readonly selected = output<PersonResult>();
  readonly create = output<void>();

  protected readonly linkButton =
    'inline-flex cursor-pointer items-center gap-1.5 text-sm font-semibold whitespace-nowrap text-neutral-900 hover:underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900';
  protected readonly neutralBadge =
    'inline-flex items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold text-neutral-600';

  protected readonly query = signal('');
  protected readonly results = signal<PersonResult[]>([]);
  protected readonly status = signal<'idle' | 'loading' | 'ready' | 'error'>('idle');

  private timer: ReturnType<typeof setTimeout> | null = null;
  /** Solo vale la respuesta de la última búsqueda. */
  private lastSearch = 0;

  protected name(person: PersonResult): string {
    return formatPerson(person);
  }

  protected meta(person: PersonResult): string {
    return personMeta(person);
  }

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
    this.timer = setTimeout(() => void this.search(text), SEARCH_DELAY_MS);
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
