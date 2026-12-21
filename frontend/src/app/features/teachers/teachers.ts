import { Component, OnDestroy, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  LucideChevronRight,
  LucideFunnelX,
  LucideGraduationCap,
  LucidePlus,
  LucidePower,
  LucideRotateCcw,
  LucideSearch,
  LucideSearchX,
  LucideShieldX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { formatPerson } from '../../shared/format/person';
import { DisciplineSelect } from '../discipline-groups/discipline-select';
import { Discipline, DisciplinesService } from '../disciplines/disciplines.service';
import { TeacherFormDialog } from './teacher-form-dialog';
import { TeacherGroups } from './teacher-groups';
import { TeacherFilters, TeacherListItem, TeachersService } from './teachers.service';
import { ScrollArea } from '../../shared/scroll/scroll-area';

/** Espera después de la última tecla antes de buscar. */
export const SEARCH_DELAY_MS = 250;

const NO_FILTERS: TeacherFilters = { search: '', disciplineId: null, includeInactive: false };

/** Por qué no hay nada para mostrar. */
type EmptyReason = 'no-matches' | 'only-inactive' | 'no-teachers';

/**
 * Profesores (US-28): quién dicta cada actividad, con los grupos vigentes de
 * cada uno y su rol. Se ven solo los activos, salvo que se pida ver también los
 * inactivos. Cada fila lleva a la ficha del profesor y cada grupo, a la suya.
 * Desde acá se da de alta un profesor (US-25).
 */
@Component({
  selector: 'app-teachers',
  imports: [
    ScrollArea,
    DisciplineSelect,
    RouterLink,
    TeacherFormDialog,
    TeacherGroups,
    LucideChevronRight,
    LucideFunnelX,
    LucideGraduationCap,
    LucidePlus,
    LucidePower,
    LucideRotateCcw,
    LucideSearch,
    LucideSearchX,
    LucideShieldX,
  ],
  templateUrl: './teachers.html',
  host: { class: 'flex min-h-[400px] flex-1 flex-col gap-6 short:gap-4' },
})
export class Teachers implements OnDestroy {
  private readonly api = inject(TeachersService);
  private readonly disciplinesApi = inject(DisciplinesService);

  protected readonly formatPerson = formatPerson;

  // ---- Filtros -----------------------------------------------------------

  protected readonly filters = signal(NO_FILTERS);
  protected readonly hasFilters = computed(
    () =>
      this.filters().search !== '' ||
      this.filters().disciplineId !== null ||
      this.filters().includeInactive,
  );

  /** Solo las activas: una inactiva no tiene grupos vigentes. */
  protected readonly disciplines = signal<Discipline[]>([]);
  protected readonly disciplinesFailed = signal(false);
  protected readonly selectedDiscipline = computed(
    () => this.disciplines().find((d) => d.id === this.filters().disciplineId) ?? null,
  );

  // ---- Listado -----------------------------------------------------------

  protected readonly status = signal<'loading' | 'ready' | 'error' | 'forbidden'>('loading');
  protected readonly teachers = signal<TeacherListItem[]>([]);
  protected readonly emptyReason = signal<EmptyReason>('no-teachers');

  /** El modal «Nuevo profesor» está abierto. */
  protected readonly creating = signal(false);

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
      const teachers = await this.api.list(filters);
      const reason =
        teachers.length === 0 && id === this.lastRequest ? await this.whyEmpty(filters) : null;
      if (id === this.lastRequest) {
        if (reason) {
          this.emptyReason.set(reason);
        }
        this.teachers.set(teachers);
        this.status.set('ready');
      }
    } catch (error) {
      if (id === this.lastRequest) {
        this.status.set(asProblem(error)?.code === 'FORBIDDEN' ? 'forbidden' : 'error');
      }
    }
  }

  /** Sin activos puede haber inactivos: antes de decir que no hay profesores cargados, se consulta. */
  private async whyEmpty(filters: TeacherFilters): Promise<EmptyReason> {
    if (filters.search.trim() !== '' || filters.disciplineId !== null) {
      return 'no-matches';
    }
    if (filters.includeInactive) {
      return 'no-teachers';
    }
    const all = await this.api.list({ ...filters, includeInactive: true });
    return all.length > 0 ? 'only-inactive' : 'no-teachers';
  }

  private async loadDisciplines(): Promise<void> {
    try {
      const disciplines = await this.disciplinesApi.list();
      this.disciplines.set(disciplines.filter((d) => d.isActive));
      this.disciplinesFailed.set(false);
    } catch {
      this.disciplinesFailed.set(true);
    }
  }

  protected retry(): void {
    this.status.set('loading');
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

  protected setFilter(change: Partial<TeacherFilters>): void {
    this.filters.update((filters) => ({ ...filters, ...change }));
    void this.load();
  }

  /**
   * El alta cierra el modal y el profesor nuevo aparece en el listado: activo
   * y sin grupos, se ve sin filtros.
   */
  protected onCreated(): void {
    this.creating.set(false);
    this.clearFilters();
  }

  protected clearFilters(): void {
    this.filters.set(NO_FILTERS);
    void this.load();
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
