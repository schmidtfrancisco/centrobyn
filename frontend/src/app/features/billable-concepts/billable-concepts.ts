import { NgTemplateOutlet } from '@angular/common';
import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  signal,
} from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import {
  LucideBadgeDollarSign,
  LucideCalendarClock,
  LucideCircleCheck,
  LucideCircleDollarSign,
  LucideCircleX,
  LucideDynamicIcon,
  LucideHistory,
  LucideIdCard,
  LucidePencil,
  LucidePlus,
  LucidePower,
  LucideRotateCcw,
  LucideStar,
  LucideTag,
  LucideTags,
  LucideTriangleAlert,
  LucideTrophy,
  LucideUsers,
  type LucideIcon,
} from '@lucide/angular';
import { problemCode } from '../../core/api/api-problem';
import { AuthService } from '../../core/auth/auth.service';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { formatMoney } from '../../shared/format/money';
import { DisciplineSelect } from '../discipline-groups/discipline-select';
import { Discipline, DisciplinesService } from '../disciplines/disciplines.service';
import { BillableConcept, BillableConceptsService, ChargeType } from './billable-concepts.service';
import { ConceptFormDialog } from './concept-form-dialog';
import { ConceptPricesDialog } from './concept-prices-dialog';
import { ConceptStatusDialog } from './concept-status-dialog';
import { MenuPlacement } from '../../shared/menu/menu-placement';
import { ScrollArea } from '../../shared/scroll/scroll-area';

/** El modal abierto sobre la pantalla, si hay uno. */
type Dialog =
  | { kind: 'create' }
  | { kind: 'edit'; concept: BillableConcept }
  | { kind: 'status'; concept: BillableConcept }
  | { kind: 'price' | 'history'; concept: BillableConcept };

/** Los conceptos de una misma categoría, disciplina o grupo, seguidos en la tabla. */
interface Block {
  id: number;
  name: string;
  concepts: BillableConcept[];
}

/** Lugar que ocupa el menú más largo: si no entra hacia abajo, se abre hacia arriba. */
const MENU_HEIGHT = 200;

/**
 * Conceptos y precios (US-79): todo lo que el club puede cobrar, en una pestaña
 * por tipo. La secretaría y el administrador crean, editan, desactivan,
 * reactivan, eligen el concepto por defecto y administran sus precios.
 */
@Component({
  selector: 'app-billable-concepts',
  imports: [
    ScrollArea,
    MenuPlacement,
    ConceptFormDialog,
    ConceptPricesDialog,
    ConceptStatusDialog,
    DisciplineIcon,
    DisciplineSelect,
    NgTemplateOutlet,
    LucideBadgeDollarSign,
    LucideCircleCheck,
    LucideCircleDollarSign,
    LucideCircleX,
    LucideDynamicIcon,
    LucideHistory,
    LucidePencil,
    LucidePlus,
    LucidePower,
    LucideRotateCcw,
    LucideStar,
    LucideTag,
    LucideTags,
    LucideTriangleAlert,
    LucideUsers,
  ],
  templateUrl: './billable-concepts.html',
  host: {
    class: 'flex min-h-[400px] flex-1 flex-col gap-6 short:gap-4',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'closeMenu()',
  },
})
export class BillableConcepts {
  private readonly api = inject(BillableConceptsService);
  private readonly disciplinesApi = inject(DisciplinesService);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  protected readonly formatMoney = formatMoney;
  protected readonly tabs: { type: ChargeType; label: string; icon: LucideIcon }[] = [
    { type: 'MEMBERSHIP', label: 'Cuota societaria', icon: LucideIdCard },
    { type: 'ACTIVITY', label: 'Actividades', icon: LucideTrophy },
    { type: 'OTHER', label: 'Esporádicos', icon: LucideCalendarClock },
  ];

  protected readonly canManage = computed(() =>
    (this.auth.user()?.roles ?? []).some((role) => role === 'ADMIN' || role === 'STAFF'),
  );

  protected disciplineFor(concept: BillableConcept): Discipline | undefined {
    return this.disciplines().find((discipline) => discipline.id === concept.group?.discipline.id);
  }

  protected readonly status = signal<'loading' | 'ready' | 'error'>('loading');
  private readonly concepts = signal<BillableConcept[]>([]);
  private readonly disciplines = signal<Discipline[]>([]);
  protected readonly disciplinesFailed = signal(false);

  // ---- Filtros -----------------------------------------------------------

  protected readonly tab = signal<ChargeType>('MEMBERSHIP');
  protected readonly showInactive = signal(false);
  protected readonly discipline = signal<Discipline | null>(null);

  /** Las inactivas se ofrecen solo si tienen algo para ver. */
  protected readonly disciplineOptions = computed(() =>
    this.disciplines().filter(
      (discipline) =>
        discipline.isActive ||
        this.concepts().some(
          (concept) =>
            concept.group?.discipline.id === discipline.id &&
            (concept.isActive || this.showInactive()),
        ),
    ),
  );

  /** Los de la pestaña, sin los demás filtros. */
  protected readonly ofTab = computed(() =>
    this.concepts().filter((concept) => concept.chargeType === this.tab()),
  );

  /** Los que se ven, en orden: el servidor manda todos y se filtran acá. */
  protected readonly visible = computed(() => {
    const disciplineId = this.tab() === 'ACTIVITY' ? this.discipline()?.id : undefined;
    const concepts = this.ofTab().filter(
      (concept) =>
        (this.showInactive() || concept.isActive) &&
        (disciplineId === undefined || concept.group?.discipline.id === disciplineId),
    );
    // Los demás ya vienen ordenados por su grupo o su categoría.
    return this.tab() === 'OTHER'
      ? concepts.sort((a, b) => (a.code ?? '').localeCompare(b.code ?? '', 'es'))
      : concepts;
  });

  // ---- Filas -------------------------------------------------------------

  protected readonly categoryBlocks = computed(() =>
    this.tab() === 'MEMBERSHIP' ? toBlocks(this.visible(), (concept) => concept.category) : [],
  );

  /** Cada disciplina con sus grupos. El ícono y el color faltan si no se pudieron cargar. */
  protected readonly disciplineBlocks = computed(() =>
    this.tab() === 'ACTIVITY'
      ? toBlocks(this.visible(), (concept) => concept.group?.discipline ?? null).map((block) => {
          const discipline = this.disciplines().find((d) => d.id === block.id);
          return {
            id: block.id,
            name: block.name,
            icon: discipline?.icon ?? '',
            colorHex: discipline?.colorHex ?? null,
            groups: toBlocks(block.concepts, (concept) => concept.group),
          };
        })
      : [],
  );

  /** La última fila cierra el marco de la tabla. */
  protected readonly lastId = computed(() => this.visible().at(-1)?.id);

  // ---- Estado ------------------------------------------------------------

  protected readonly actionError = signal<string | null>(null);
  protected readonly openMenuId = signal<number | null>(null);
  protected readonly menuOpensUp = signal(false);
  protected readonly dialog = signal<Dialog | null>(null);
  private readonly markingDefault = signal(false);

  constructor() {
    void this.load().then(() => this.revealTarget());
    void this.loadDisciplines();
  }

  /** Desde Categorías y Facturación, deja a la vista el dato que se quiere corregir. */
  private revealTarget(): void {
    const params = this.route.snapshot.queryParamMap;
    const id = Number(params.get('concepto'));
    const concept = this.concepts().find((item) => item.id === id);
    const category = Number(params.get('categoria'));
    if (concept) {
      this.tab.set(concept.chargeType);
      this.showInactive.set(!concept.isActive);
    }
    const target = concept
      ? `[data-concept-id="${concept.id}"]`
      : category
        ? `[data-category="${category}"]`
        : null;
    if (target) {
      afterNextRender(
        () => this.host.nativeElement.querySelector(target)?.scrollIntoView?.({ block: 'center' }),
        { injector: this.injector },
      );
    }
  }

  protected async load(): Promise<void> {
    try {
      this.concepts.set(await this.api.list());
      this.status.set('ready');
    } catch {
      if (this.status() !== 'ready') {
        this.status.set('error');
      } else {
        this.actionError.set('No pudimos actualizar los conceptos. Recargá la página.');
      }
    }
  }

  /** Para el filtro y para el ícono y el color de cada una. */
  private async loadDisciplines(): Promise<void> {
    this.disciplinesFailed.set(false);
    try {
      this.disciplines.set(await this.disciplinesApi.list());
    } catch {
      this.disciplinesFailed.set(true);
    }
  }

  protected retry(): void {
    this.status.set('loading');
    void this.load();
    if (this.disciplinesFailed()) {
      void this.loadDisciplines();
    }
  }

  protected chooseTab(tab: ChargeType): void {
    this.closeMenu();
    this.tab.set(tab);
  }

  // ---- Menú de cada concepto ---------------------------------------------

  protected toggleMenu(id: number, event: Event): void {
    const { top, bottom } = (event.currentTarget as HTMLElement).getBoundingClientRect();
    this.menuOpensUp.set(window.innerHeight - bottom < MENU_HEIGHT && top > MENU_HEIGHT);
    this.openMenuId.update((open) => (open === id ? null : id));
  }

  protected closeMenu(): void {
    this.openMenuId.set(null);
  }

  /** Un clic fuera de los menús cierra el abierto. */
  protected onDocumentClick(event: MouseEvent): void {
    if (this.openMenuId() === null) {
      return;
    }
    const target = event.target as Element | null;
    if (!target?.closest('[data-row-menu]')) {
      this.closeMenu();
    }
  }

  /** Ni el que ya lo es, ni un esporádico, ni la tarifa de un grupo para una categoría. */
  protected canBeDefault(concept: BillableConcept): boolean {
    const isRate = concept.group !== null && concept.category !== null;
    return !concept.isDefault && concept.chargeType !== 'OTHER' && !isRate;
  }

  // ---- Acciones ----------------------------------------------------------

  protected open(dialog: Dialog): void {
    this.closeMenu();
    this.actionError.set(null);
    this.dialog.set(dialog);
  }

  protected closeDialog(): void {
    this.dialog.set(null);
  }

  /** Después de un cambio se vuelve a pedir el listado. */
  protected async onSaved(): Promise<void> {
    this.closeDialog();
    await this.load();
  }

  /** El concepto nuevo queda a la vista: en su pestaña y sin un filtro que lo tape. */
  protected async onCreated(concept: BillableConcept): Promise<void> {
    this.tab.set(concept.chargeType);
    if (concept.group && this.discipline()?.id !== concept.group.discipline.id) {
      this.discipline.set(null);
    }
    await this.onSaved();
  }

  protected async makeDefault(concept: BillableConcept): Promise<void> {
    this.closeMenu();
    if (this.markingDefault()) {
      return;
    }
    this.markingDefault.set(true);
    this.actionError.set(null);
    try {
      await this.api.makeDefault(concept.id);
    } catch (error) {
      this.actionError.set(makeDefaultFailure(concept, problemCode(error)));
    } finally {
      this.markingDefault.set(false);
    }
    await this.load();
  }
}

function makeDefaultFailure(concept: BillableConcept, code: string | null): string {
  switch (code) {
    // Solo se ofrece en los que pueden serlo: si se rechaza, es que lo desactivaron.
    case 'CANNOT_MAKE_DEFAULT':
      return `${concept.fullName} se desactivó y no se puede marcar como por defecto.`;
    case 'CONCEPT_NOT_FOUND':
      return `${concept.fullName} ya no existe.`;
    case 'FORBIDDEN':
      return 'Solo la secretaría o un administrador pueden cambiar los conceptos.';
    default:
      return `No pudimos marcar ${concept.fullName} como por defecto. Probá de nuevo en unos minutos.`;
  }
}

/** Junta los conceptos del mismo dueño, en el orden en que llegan. */
function toBlocks(
  concepts: BillableConcept[],
  ownerOf: (concept: BillableConcept) => { id: number; name: string } | null,
): Block[] {
  const blocks = new Map<number, Block>();
  for (const concept of concepts) {
    const owner = ownerOf(concept);
    if (owner) {
      const block = blocks.get(owner.id) ?? { id: owner.id, name: owner.name, concepts: [] };
      block.concepts.push(concept);
      blocks.set(owner.id, block);
    }
  }
  return [...blocks.values()];
}
