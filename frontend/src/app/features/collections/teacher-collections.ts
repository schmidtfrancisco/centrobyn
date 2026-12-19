import {
  Component,
  ElementRef,
  OnInit,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { LucideCheck, LucideChevronDown, LucideUsers } from '@lucide/angular';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { Discipline, DisciplinesService } from '../disciplines/disciplines.service';
import { CollectionCard } from './collection-card';
import { CollectionsList, currentMonth } from './collections-list';
import { CollectionsPanel } from './collections-panel';
import { CollectionsService, TeacherCollections } from './collections.service';

/**
 * Solapa Cobros por grupo de la ficha del profesor (US-103): lo cobrado en el
 * mes elegido en cada uno de los grupos que da hoy, por separado. Se pide cada
 * vez que se abre.
 */
@Component({
  selector: 'app-teacher-collections',
  imports: [
    CollectionCard,
    CollectionsPanel,
    DisciplineIcon,
    LucideCheck,
    LucideChevronDown,
    LucideUsers,
  ],
  host: {
    class: 'flex flex-none flex-col',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'open.set(false)',
  },
  template: `
    <h2 class="sr-only">Cobros por grupo</h2>
    <app-collections-panel
      [list]="list"
      [month]="month()"
      [canExport]="chosen().length > 0"
      (monthChanged)="changeMonth($event)"
    >
      <div #groupFilter filters class="relative flex w-[260px] flex-col gap-1.5">
        <div id="cobros-grupos" class="text-xs font-semibold text-neutral-500">Grupos</div>
        <button
          type="button"
          id="cobros-grupos-valor"
          aria-labelledby="cobros-grupos cobros-grupos-valor"
          [attr.aria-expanded]="open()"
          [disabled]="groups().length === 0"
          class="flex h-10 w-full items-center gap-2 rounded-md border bg-white px-3 text-left text-sm focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900 enabled:cursor-pointer enabled:hover:border-neutral-300 disabled:cursor-not-allowed disabled:text-neutral-500"
          (click)="open.set(!open())"
        >
          <svg lucideUsers [size]="16" aria-hidden="true" class="flex-none text-neutral-500"></svg>
          <span class="min-w-0 flex-1 truncate">{{ selectionLabel() }}</span>
          <svg
            lucideChevronDown
            [size]="16"
            aria-hidden="true"
            class="flex-none text-neutral-500"
          ></svg>
        </button>
        @if (open()) {
          <div
            role="group"
            aria-labelledby="cobros-grupos"
            class="absolute top-[calc(100%+4px)] left-0 z-30 flex max-h-60 w-full flex-col overflow-y-auto rounded-lg border bg-white p-1"
          >
            @for (group of groups(); track group.id) {
              @let checked = chosen().includes(group.id);
              <button
                type="button"
                role="checkbox"
                [attr.aria-checked]="checked"
                [title]="group.discipline.name + ' · ' + group.name"
                class="flex w-full flex-none cursor-pointer items-center gap-2 rounded-md px-3 py-2 text-left text-sm hover:bg-neutral-100 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900"
                (click)="toggle(group.id)"
              >
                <span
                  class="flex size-4 flex-none items-center justify-center rounded-xs border"
                  [class]="
                    checked
                      ? 'border-neutral-900 bg-neutral-900 text-white'
                      : 'border-neutral-300 bg-white'
                  "
                >
                  @if (checked) {
                    <svg lucideCheck [size]="12" aria-hidden="true"></svg>
                  }
                </span>
                @if (disciplineOf(group.discipline.id); as discipline) {
                  <app-discipline-icon [icon]="discipline.icon" [color]="discipline.colorHex" />
                }
                <span class="min-w-0 wrap-anywhere">{{ group.name }}</span>
              </button>
            }
          </div>
        }
      </div>

      @if (groups().length === 0) {
        <p class="py-16 text-center text-sm text-neutral-500">
          El profesor hoy no da ningún grupo.
        </p>
      } @else if (chosen().length === 0) {
        <p class="py-16 text-center text-sm text-neutral-500">
          Elegí al menos un grupo para ver sus cobros.
        </p>
      } @else {
        @for (item of list.data()?.groups; track item.group.id) {
          <app-collection-card
            [name]="item.group.name"
            [discipline]="disciplineOf(item.group.discipline.id)"
            [role]="item.role"
            [charges]="item"
          />
        }
      }
    </app-collections-panel>
  `,
})
export class TeacherCollectionsTab implements OnInit {
  private readonly api = inject(CollectionsService);
  private readonly disciplinesApi = inject(DisciplinesService);
  private readonly groupFilter = viewChild<ElementRef<HTMLElement>>('groupFilter');

  readonly teacherId = input.required<number>();
  /** Lo del mes en curso en todos sus grupos, cada vez que llega: la ficha muestra el total. */
  readonly current = output<TeacherCollections>();

  protected readonly month = signal(currentMonth());
  protected readonly open = signal(false);
  /** `null`: todos los que da hoy. */
  private readonly selected = signal<readonly number[] | null>(null);
  private readonly disciplines = signal<Discipline[]>([]);

  protected readonly list = new CollectionsList<TeacherCollections>(
    () => this.fetch(),
    () => this.api.exportOfTeacher(this.teacherId(), this.month(), this.selected()),
    () => {
      // Dejó de dar alguno de los elegidos: se vuelve a todos los que da hoy.
      const hadSelection = this.selected() !== null;
      this.selected.set(null);
      return hadSelection;
    },
  );

  protected readonly groups = computed(() => this.list.data()?.teacherGroups ?? []);
  protected readonly chosen = computed(
    () => this.selected() ?? this.groups().map((group) => group.id),
  );
  protected readonly selectionLabel = computed(() => {
    const [chosen, total] = [this.chosen().length, this.groups().length];
    if (total === 0) {
      return this.list.data() ? 'Sin grupos' : 'Todos los grupos';
    }
    if (chosen === 0) {
      return 'Ningún grupo';
    }
    return chosen === total ? `Todos los grupos (${total})` : `${chosen} de ${total} grupos`;
  });

  ngOnInit(): void {
    void this.list.load();
    void this.loadDisciplines();
  }

  private async fetch(): Promise<TeacherCollections> {
    const [month, selected] = [this.month(), this.selected()];
    const data = await this.api.ofTeacher(this.teacherId(), month, selected);
    if (selected === null && month === currentMonth()) {
      this.current.emit(data);
    }
    return data;
  }

  /** Solo para el ícono de cada una: si falla, el listado se ve igual. */
  private async loadDisciplines(): Promise<void> {
    try {
      this.disciplines.set(await this.disciplinesApi.list());
    } catch {
      this.disciplines.set([]);
    }
  }

  protected disciplineOf(id: number): Discipline | null {
    return this.disciplines().find((discipline) => discipline.id === id) ?? null;
  }

  protected changeMonth(month: string): void {
    this.month.set(month);
    this.reload();
  }

  protected toggle(id: number): void {
    const chosen = this.chosen();
    const all = this.groups().map((group) => group.id);
    const next = all.filter((groupId) => (groupId === id) !== chosen.includes(groupId));
    this.selected.set(next.length === all.length ? null : next);
    this.reload();
  }

  /** Sin ninguno elegido no hay nada que pedir: para la API, no nombrarlos es pedir todos. */
  private reload(): void {
    if (this.selected()?.length === 0) {
      this.list.cancel();
    } else {
      void this.list.load();
    }
  }

  protected onDocumentClick(event: MouseEvent): void {
    const filter = this.groupFilter()?.nativeElement;
    if (filter && !event.composedPath().includes(filter)) {
      this.open.set(false);
    }
  }
}
