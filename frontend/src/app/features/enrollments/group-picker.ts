import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { LucideCheck, LucideLoaderCircle, LucideSearch, LucideSearchX } from '@lucide/angular';
import {
  DisciplineGroupListItem,
  DisciplineGroupsService,
} from '../discipline-groups/discipline-groups.service';
import { groupLabel } from './enrollment-messages';
import { GroupSummary } from './group-summary';

/** Minúsculas y sin tildes: «voley» encuentra «Vóley». */
function normalize(text: string): string {
  return text.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
}

/**
 * Selector del grupo al inscribir desde la ficha del socio (US-29). Ofrece
 * solo los grupos activos de disciplinas activas y los filtra por nombre del
 * grupo o de la disciplina.
 */
@Component({
  selector: 'app-group-picker',
  imports: [GroupSummary, LucideCheck, LucideLoaderCircle, LucideSearch, LucideSearchX],
  host: { class: 'flex flex-col gap-1.5' },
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
        type="text"
        autocomplete="off"
        placeholder="Buscar grupo por nombre o disciplina…"
        class="h-10 w-full rounded-md border border-neutral-200 bg-white pr-3 pl-9 text-sm outline-none hover:border-neutral-300 focus:border-neutral-900"
        [id]="inputId()"
        [value]="query()"
        (input)="query.set(searchInput.value)"
        (keydown.enter)="$event.preventDefault()"
      />
    </div>
    @switch (status()) {
      @case ('loading') {
        <div role="status" class="flex items-center gap-2 py-2 text-sm text-neutral-500">
          <svg lucideLoaderCircle [size]="16" aria-hidden="true" class="animate-spin"></svg>
          Cargando los grupos…
        </div>
      }
      @case ('error') {
        <p role="alert" class="text-sm text-danger">
          No pudimos cargar los grupos.
          <button
            type="button"
            class="cursor-pointer font-semibold underline underline-offset-2"
            (click)="load()"
          >
            Reintentar
          </button>
        </p>
      }
      @case ('ready') {
        @if (results().length === 0) {
          <div
            class="flex items-center justify-center gap-2 rounded-lg border bg-white px-4 py-6 text-sm text-neutral-500"
          >
            <svg lucideSearchX [size]="16" aria-hidden="true"></svg>
            {{
              groups().length === 0 ? 'No hay grupos activos' : 'No se encontraron grupos activos'
            }}
          </div>
        } @else {
          <ul
            aria-label="Grupos encontrados"
            class="flex max-h-60 flex-col overflow-y-auto rounded-lg border bg-white"
          >
            @for (group of results(); track group.id) {
              <li class="border-b last:border-b-0">
                <button
                  type="button"
                  class="flex w-full cursor-pointer items-center justify-between gap-4 px-4 py-3 text-left hover:bg-neutral-100 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900"
                  [attr.aria-label]="'Seleccionar ' + groupLabel(group)"
                  (click)="selected.emit(group)"
                >
                  <app-group-summary [group]="group" />
                  <span
                    class="inline-flex flex-none items-center gap-1.5 text-13 font-semibold whitespace-nowrap"
                  >
                    <svg lucideCheck [size]="16" aria-hidden="true"></svg>
                    Seleccionar
                  </span>
                </button>
              </li>
            }
          </ul>
        }
      }
    }
  `,
})
export class GroupPicker implements OnInit {
  private readonly api = inject(DisciplineGroupsService);

  readonly inputId = input.required<string>();
  readonly selected = output<DisciplineGroupListItem>();

  protected readonly groupLabel = groupLabel;
  protected readonly query = signal('');
  protected readonly status = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly groups = signal<DisciplineGroupListItem[]>([]);

  /** Cada palabra tiene que estar en el grupo o en su disciplina. */
  protected readonly results = computed(() => {
    const words = normalize(this.query()).split(/\s+/).filter(Boolean);
    return this.groups().filter((group) => {
      const text = normalize(`${group.discipline.name} ${group.name}`);
      return words.every((word) => text.includes(word));
    });
  });

  ngOnInit(): void {
    void this.load();
  }

  protected async load(): Promise<void> {
    this.status.set('loading');
    try {
      this.groups.set(
        await this.api.list({
          search: '',
          disciplineId: null,
          gender: null,
          withCapacity: false,
          includeInactive: false,
        }),
      );
      this.status.set('ready');
    } catch {
      this.status.set('error');
    }
  }
}
