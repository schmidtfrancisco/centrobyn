import { Component, OnDestroy, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  LucideChevronRight,
  LucideFunnelX,
  LucidePencil,
  LucidePlus,
  LucidePower,
  LucideRotateCcw,
  LucideSearch,
  LucideSearchX,
  LucideShieldX,
  LucideSlidersHorizontal,
  LucideTriangleAlert,
  LucideUsers,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { formatPerson } from '../../shared/format/person';
import { Discipline, DisciplinesService } from '../disciplines/disciplines.service';
import { formatAgeRange } from '../member-categories/age-range';
import { DisciplineGroupFormDialog } from './discipline-group-form-dialog';
import {
  DisciplineGroupFilters,
  DisciplineGroupListItem,
  DisciplineGroupsService,
  GroupGender,
} from './discipline-groups.service';
import { DisciplineSelect } from './discipline-select';
import { FilterToggle } from './filter-toggle';

/** Espera después de la última tecla antes de buscar. */
export const SEARCH_DELAY_MS = 250;

const NO_FILTERS: DisciplineGroupFilters = {
  search: '',
  disciplineId: null,
  gender: null,
  withCapacity: false,
  includeInactive: false,
};

const GENDER_OPTIONS: { value: GroupGender | null; label: string }[] = [
  { value: null, label: 'Todos' },
  { value: 'FEMALE', label: 'Femenino' },
  { value: 'MALE', label: 'Masculino' },
  { value: 'MIXED', label: 'Mixto' },
];

/** El modal abierto sobre la pantalla, si hay uno: un alta o la edición de un grupo. */
type Dialog = { group: DisciplineGroupListItem | null };

/** Una disciplina con sus grupos, como bloque de la tabla. */
interface DisciplineBlock {
  discipline: DisciplineGroupListItem['discipline'];
  groups: DisciplineGroupListItem[];
}

/**
 * Grupos (US-35): todos los grupos del club por disciplina, con buscador y
 * filtros que se combinan. Se ven solo los activos, salvo que se pida ver
 * también los desactivados. Cada fila lleva a la ficha del grupo. Crear y
 * editar (US-19) se hace en un modal sobre la pantalla.
 */
@Component({
  selector: 'app-discipline-groups',
  imports: [
    DisciplineGroupFormDialog,
    DisciplineIcon,
    DisciplineSelect,
    FilterToggle,
    RouterLink,
    LucideChevronRight,
    LucideFunnelX,
    LucidePencil,
    LucidePlus,
    LucidePower,
    LucideRotateCcw,
    LucideSearch,
    LucideSearchX,
    LucideShieldX,
    LucideSlidersHorizontal,
    LucideTriangleAlert,
    LucideUsers,
  ],
  templateUrl: './discipline-groups.html',
  host: { class: 'flex flex-1 flex-col gap-6' },
})
export class DisciplineGroups implements OnDestroy {
  private readonly api = inject(DisciplineGroupsService);
  private readonly disciplinesApi = inject(DisciplinesService);

  protected readonly genderOptions = GENDER_OPTIONS;
  protected readonly formatAgeRange = formatAgeRange;
  protected readonly formatPerson = formatPerson;

  // ---- Filtros -----------------------------------------------------------

  protected readonly filters = signal(NO_FILTERS);
  protected readonly showMore = signal(false);

  private readonly allDisciplines = signal<Discipline[]>([]);
  protected readonly disciplinesFailed = signal(false);
  /** Las inactivas se pueden elegir solo mientras se ven los desactivados. */
  protected readonly disciplines = computed(() =>
    this.allDisciplines().filter((d) => d.isActive || this.filters().includeInactive),
  );

  protected readonly selectedDiscipline = computed(
    () => this.disciplines().find((d) => d.id === this.filters().disciplineId) ?? null,
  );

  /** Cuántos filtros hay puestos dentro de «Más filtros». */
  protected readonly moreCount = computed(() => {
    const { gender, withCapacity, includeInactive } = this.filters();
    return [gender !== null, withCapacity, includeInactive].filter(Boolean).length;
  });
  protected readonly hasFilters = computed(
    () =>
      this.filters().search !== '' || this.filters().disciplineId !== null || this.moreCount() > 0,
  );

  // ---- Listado -----------------------------------------------------------

  protected readonly status = signal<'loading' | 'ready' | 'error' | 'forbidden'>('loading');
  private readonly groups = signal<DisciplineGroupListItem[]>([]);
  /** Los filtros con los que se pidió lo que se está viendo. */
  protected readonly applied = signal(NO_FILTERS);
  /** Si algún filtro recorta lo que se ve (ver los desactivados no recorta: suma). */
  protected readonly narrowed = computed(() => {
    const { search, disciplineId, gender, withCapacity } = this.applied();
    return search.trim() !== '' || disciplineId !== null || gender !== null || withCapacity;
  });

  /** El servidor ya los manda ordenados por disciplina. */
  protected readonly blocks = computed(() => {
    const blocks: DisciplineBlock[] = [];
    for (const group of this.groups()) {
      const last = blocks.at(-1);
      if (last?.discipline.id === group.discipline.id) {
        last.groups.push(group);
      } else {
        blocks.push({ discipline: group.discipline, groups: [group] });
      }
    }
    return blocks;
  });

  protected readonly dialog = signal<Dialog | null>(null);

  private timer: ReturnType<typeof setTimeout> | null = null;
  /** Solo vale la respuesta del último pedido. */
  private lastRequest = 0;

  constructor() {
    void this.load();
    void this.loadDisciplines();
  }

  private async load(): Promise<void> {
    this.cancelSearch();
    const id = ++this.lastRequest;
    const filters = this.filters();
    try {
      const groups = await this.api.list(filters);
      if (id === this.lastRequest) {
        this.groups.set(groups);
        this.applied.set(filters);
        this.status.set('ready');
      }
    } catch (error) {
      if (id === this.lastRequest) {
        this.status.set(asProblem(error)?.code === 'FORBIDDEN' ? 'forbidden' : 'error');
      }
    }
  }

  private async loadDisciplines(): Promise<void> {
    try {
      this.allDisciplines.set(await this.disciplinesApi.list());
      this.disciplinesFailed.set(false);
    } catch {
      this.disciplinesFailed.set(true);
    }
  }

  protected retry(): void {
    this.status.set('loading');
    void this.load();
  }

  protected closeDialog(): void {
    this.dialog.set(null);
  }

  /** Después de guardar se vuelve a pedir el listado, con los filtros que haya puestos. */
  protected onSaved(): void {
    this.dialog.set(null);
    void this.load();
  }

  /** Si las disciplinas no se habían podido cargar, se piden de nuevo al abrir el filtro. */
  protected onDisciplinesOpened(): void {
    if (this.disciplinesFailed()) {
      void this.loadDisciplines();
    }
  }

  protected onSearch(search: string): void {
    this.filters.update((filters) => ({ ...filters, search }));
    this.cancelSearch();
    this.timer = setTimeout(() => void this.load(), SEARCH_DELAY_MS);
  }

  protected setFilter(change: Partial<DisciplineGroupFilters>): void {
    const filters = { ...this.filters(), ...change };
    // Al dejar de ver los desactivados, una disciplina inactiva deja de ser una opción.
    const discipline = this.allDisciplines().find((d) => d.id === filters.disciplineId);
    if (discipline && !discipline.isActive && !filters.includeInactive) {
      filters.disciplineId = null;
    }
    this.filters.set(filters);
    void this.load();
  }

  protected clearFilters(): void {
    this.filters.set(NO_FILTERS);
    void this.load();
  }

  /** Las flechas eligen el género anterior o el siguiente, como en un grupo de radios. */
  protected onGenderKey(event: KeyboardEvent): void {
    const forward = event.key === 'ArrowRight' || event.key === 'ArrowDown';
    if (!forward && event.key !== 'ArrowLeft' && event.key !== 'ArrowUp') {
      return;
    }
    event.preventDefault();
    const count = GENDER_OPTIONS.length;
    const current = GENDER_OPTIONS.findIndex((o) => o.value === this.filters().gender);
    const next = (current + (forward ? 1 : -1) + count) % count;
    this.setFilter({ gender: GENDER_OPTIONS[next].value });
    const group = event.currentTarget as HTMLElement;
    group.querySelectorAll<HTMLElement>('[role="radio"]')[next].focus();
  }

  private cancelSearch(): void {
    if (this.timer) {
      clearTimeout(this.timer);
      this.timer = null;
    }
  }

  ngOnDestroy(): void {
    this.cancelSearch();
  }
}
