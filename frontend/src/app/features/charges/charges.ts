import { Component, OnDestroy, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, ParamMap, Router, RouterLink } from '@angular/router';
import {
  LucideBan,
  LucideCalendarClock,
  LucideCalendarPlus,
  LucideChevronDown,
  LucideChevronLeft,
  LucideChevronRight,
  LucideChevronUp,
  LucideCircleCheck,
  LucideCircleDollarSign,
  LucideClock,
  LucideFilePlus,
  LucideFileText,
  LucideFunnelX,
  LucideIdCard,
  LucidePlus,
  LucideRepeat,
  LucideRotateCcw,
  LucideSearch,
  LucideSearchX,
  LucideShieldX,
  LucideSlidersHorizontal,
  LucideUsersRound,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { AuthService } from '../../core/auth/auth.service';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { formatDate, monthName, todayIso } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { formatPerson } from '../../shared/format/person';
import {
  BillableConcept,
  BillableConceptsService,
  ChargeType,
} from '../billable-concepts/billable-concepts.service';
import { Discipline, DisciplinesService } from '../disciplines/disciplines.service';
import {
  MemberCategoriesService,
  MemberCategory,
} from '../member-categories/member-categories.service';
import { chargeConcept, shortPeriod } from '../payments/charge-label';
import { CancellingCharge, CancellingMember, ChargeCancelDialog } from './charge-cancel-dialog';
import { BillingPeriod, ChargeIssueService } from './charge-issue.service';
import {
  CHARGE_PAGE_SIZES,
  Charge,
  ChargeGroup,
  ChargePage,
  ChargePageSize,
  ChargeQuery,
  ChargeStatus,
  ChargesService,
} from './charges.service';
import { CheckList, CheckOption } from './check-list';
import { MenuPlacement } from '../../shared/menu/menu-placement';
import { ScrollArea } from '../../shared/scroll/scroll-area';

/** Espera después de la última tecla antes de buscar. */
export const SEARCH_DELAY_MS = 250;

type Filters = Omit<ChargeQuery, 'page' | 'size'>;

/** Lo que deja «Limpiar filtros»: los cargos del mes actual. */
const NO_FILTERS: Filters = {
  search: '',
  periodIds: [],
  statuses: [],
  conceptIds: [],
  disciplineId: null,
  categoryId: null,
};

const DEFAULT_QUERY: ChargeQuery = { ...NO_FILTERS, page: 0, size: 50 };

const STATUS_OPTIONS: CheckOption<ChargeStatus>[] = [
  { value: 'PENDING', label: 'Pendiente' },
  { value: 'PAID', label: 'Pagado' },
  { value: 'CANCELLED', label: 'Anulado' },
];

const TYPE_ORDER: ChargeType[] = ['MEMBERSHIP', 'ACTIVITY', 'OTHER'];

/** Un botón de página o un salto (`…`) entre páginas lejanas. */
type PageLink = number | 'gap';

/** Una agrupación del listado, con sus cargos de esta página. */
interface Section {
  key: string;
  chargeType: ChargeType;
  title: string;
  discipline: { icon: string; colorHex: string } | null;
  totalAmount: number;
  note: string | null;
  items: Charge[];
}

interface Cancelling {
  member: CancellingMember;
  charge: CancellingCharge;
}

const COUNT = new Intl.NumberFormat('es-AR');

/**
 * Cargos emitidos (US-45): los del mes actual, agrupados por concepto, con sus
 * totales; se buscan por socio y se filtran por período, estado, concepto,
 * disciplina y categoría. Lo pedido queda en la dirección, así al volver de la
 * ficha se ve lo mismo. El contador solo los ve: emitir (US-48), generar (US-43)
 * y anular (US-46) son de la secretaría y el administrador.
 */
@Component({
  selector: 'app-charges',
  imports: [
    ScrollArea,
    MenuPlacement,
    ChargeCancelDialog,
    CheckList,
    DisciplineIcon,
    RouterLink,
    LucideBan,
    LucideCalendarClock,
    LucideCalendarPlus,
    LucideChevronDown,
    LucideChevronLeft,
    LucideChevronRight,
    LucideChevronUp,
    LucideCircleCheck,
    LucideCircleDollarSign,
    LucideClock,
    LucideFilePlus,
    LucideFileText,
    LucideFunnelX,
    LucideIdCard,
    LucidePlus,
    LucideRepeat,
    LucideRotateCcw,
    LucideSearch,
    LucideSearchX,
    LucideShieldX,
    LucideSlidersHorizontal,
    LucideUsersRound,
  ],
  templateUrl: './charges.html',
  host: {
    class: 'flex min-h-[400px] flex-1 flex-col gap-6 short:gap-4',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'openMenu.set(null)',
  },
})
export class Charges implements OnDestroy {
  private readonly api = inject(ChargesService);
  private readonly periodsApi = inject(ChargeIssueService);
  private readonly conceptsApi = inject(BillableConceptsService);
  private readonly disciplinesApi = inject(DisciplinesService);
  private readonly categoriesApi = inject(MemberCategoriesService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly pageSizes = CHARGE_PAGE_SIZES;
  protected readonly statusOptions = STATUS_OPTIONS;
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPerson = formatPerson;
  protected readonly shortPeriod = shortPeriod;
  protected readonly formatCount = (value: number) => COUNT.format(value);
  protected readonly selectionLabel = (count: number) =>
    count === 0 ? 'Todos' : count === 1 ? '1 seleccionado' : `${count} seleccionados`;

  /** Emitir, anular y entrar a la ficha del socio: lo que el contador no puede. */
  protected readonly canManage = computed(() =>
    (this.auth.user()?.roles ?? []).some((role) => role === 'ADMIN' || role === 'STAFF'),
  );

  /** Lo que se pidió por última vez; la búsqueda cambia después de la espera, no con cada tecla. */
  protected readonly query = signal<ChargeQuery>(DEFAULT_QUERY);
  /** Lo que está escrito en el buscador. */
  protected readonly searchText = signal('');

  protected readonly status = signal<'loading' | 'ready' | 'error' | 'forbidden'>('loading');
  private readonly result = signal<ChargePage | null>(null);
  /** Falló un pedido posterior al primero: se sigue viendo lo anterior. */
  protected readonly refreshFailed = signal(false);

  protected readonly total = computed(() => this.result()?.total ?? 0);
  protected readonly totalAmount = computed(() => this.result()?.totalAmount ?? 0);
  /** Sin los anulados. */
  protected readonly countedCharges = computed(() =>
    (this.result()?.groups ?? []).reduce((sum, group) => sum + group.count, 0),
  );

  // ---- Opciones de los filtros -------------------------------------------

  private readonly concepts = signal<BillableConcept[]>([]);
  private readonly disciplines = signal<Discipline[]>([]);
  private readonly categories = signal<MemberCategory[]>([]);
  /** Alguna de las listas no se pudo cargar. */
  protected readonly optionsFailed = signal(false);

  private readonly today = todayIso().split('-').map(Number);
  /** El mes que se ve sin filtros: `Diciembre 2026`. */
  protected readonly currentMonth = `${monthName(this.today[1])} ${this.today[0]}`;
  /** El año que se ve en el filtro de período. */
  protected readonly periodYear = signal(this.today[0]);
  private readonly periodsByYear = signal<ReadonlyMap<number, BillingPeriod[]>>(new Map());
  protected readonly periodsFailed = signal(false);

  /** Del más reciente al más viejo; `null` mientras cargan. */
  protected readonly periodOptions = computed<CheckOption<number>[] | null>(() => {
    const periods = this.periodsByYear().get(this.periodYear());
    return (
      periods?.map((period) => ({ value: period.id, label: shortPeriod(period) })).reverse() ?? null
    );
  });

  private readonly currentPeriodId = computed(
    () =>
      this.periodsByYear()
        .get(this.today[0])
        ?.find((period) => period.month === this.today[1])?.id ?? null,
  );

  /** Sin ninguno elegido se ve el mes actual: es el que aparece tildado. */
  protected readonly selectedPeriodIds = computed<readonly number[]>(() => {
    const chosen = this.query().periodIds;
    const current = this.currentPeriodId();
    return chosen.length || current === null ? chosen : [current];
  });

  protected readonly conceptOptions = computed<CheckOption<number>[]>(() =>
    this.concepts()
      .map((concept) => ({
        type: TYPE_ORDER.indexOf(concept.chargeType),
        value: concept.id,
        label:
          (concept.chargeType === 'MEMBERSHIP' ? 'Cuota societaria · ' : '') +
          concept.fullName +
          (concept.isActive ? '' : ' (inactivo)'),
      }))
      .sort((a, b) => a.type - b.type || a.label.localeCompare(b.label, 'es')),
  );
  protected readonly disciplineOptions = computed(() => named(this.disciplines()));
  protected readonly categoryOptions = computed(() => named(this.categories()));

  protected readonly showMore = signal(false);
  /** Cuántos filtros de «Más filtros» están puestos. */
  protected readonly moreCount = computed(() => moreFilters(this.query()));
  protected readonly hasFilters = computed(
    () =>
      this.searchText().trim() !== '' || this.query().periodIds.length > 0 || this.moreCount() > 0,
  );

  // ---- Listado -----------------------------------------------------------

  /**
   * Todas las agrupaciones que cumplen los filtros, para que el desglose se vea
   * completo en cualquier página; las que no tienen cargos en esta lo dicen.
   */
  protected readonly sections = computed<Section[]>(() => {
    const result = this.result();
    if (!result) {
      return [];
    }
    const sections = result.groups.map((group) => ({
      group,
      items: result.items.filter((charge) => groupKey(charge.group) === groupKey(group)),
    }));
    const present = sections.filter((section) => section.items.length > 0);
    return sections.map(({ group, items }) => {
      // La primera y la última de la página pueden seguir en la de al lado.
      const startsHere = result.page === 0 || items !== present[0]?.items;
      const endsHere =
        (result.page + 1) * result.size >= result.total ||
        items !== present[present.length - 1]?.items;
      return {
        key: groupKey(group),
        chargeType: group.chargeType,
        title: groupTitle(group),
        discipline: this.disciplines().find((d) => d.id === group.discipline?.id) ?? null,
        totalAmount: group.totalAmount,
        note: items.length
          ? cancelledNote(items, startsHere && endsHere)
          : elsewhereNote(group.count),
        items,
      };
    });
  });

  protected readonly pageCount = computed(() =>
    Math.max(1, Math.ceil(this.total() / this.query().size)),
  );

  /** «Mostrando 51–63 de 63». */
  protected readonly range = computed(() => {
    const { page, size } = this.query();
    return {
      from: this.total() === 0 ? 0 : page * size + 1,
      to: Math.min(this.total(), (page + 1) * size),
    };
  });

  /** La primera, la última y las vecinas de la actual; el resto se resume en `…`. */
  protected readonly pageLinks = computed<PageLink[]>(() => {
    const count = this.pageCount();
    const current = this.query().page;
    const links: PageLink[] = [];
    for (let i = 0; i < count; i++) {
      if (i === 0 || i === count - 1 || Math.abs(i - current) <= 1) {
        links.push(i);
      } else if (links[links.length - 1] !== 'gap') {
        links.push('gap');
      }
    }
    return links;
  });

  /** El desplegable abierto: `issue`, `period`, `status`, `concept` o `row-<id>`. */
  protected readonly openMenu = signal<string | null>(null);
  protected readonly cancelling = signal<Cancelling | null>(null);

  private timer: ReturnType<typeof setTimeout> | null = null;
  /** Solo vale la respuesta del último pedido. */
  private lastRequest = 0;

  constructor() {
    const query = fromParams(this.route.snapshot.queryParamMap);
    this.query.set(query);
    this.searchText.set(query.search);
    this.showMore.set(moreFilters(query) > 0);
    void this.load();
    void this.loadPeriods();
    void this.loadOptions();
  }

  // ---- Carga -------------------------------------------------------------

  /**
   * Deja los filtros en la dirección. Solo navega si cambiaron: al entrar a la
   * pantalla la dirección ya los tiene, y navegar en medio de esa navegación la
   * cancela (el menú y la miga de pan quedarían en la pantalla anterior).
   */
  private syncUrl(query: ChargeQuery): void {
    const params = toParams(query);
    const current = this.route.snapshot.queryParamMap;
    if (Object.entries(params).some(([key, value]) => current.get(key) !== value)) {
      void this.router.navigate([], {
        relativeTo: this.route,
        queryParams: params,
        replaceUrl: true,
      });
    }
  }

  protected async load(): Promise<void> {
    this.cancelSearch();
    const id = ++this.lastRequest;
    const query = this.query();
    this.syncUrl(query);
    try {
      const result = await this.api.list(query);
      if (id !== this.lastRequest) {
        return;
      }
      // Si la página quedó vacía (por ejemplo, al anular el último), se va a la última con cargos.
      if (result.items.length === 0 && result.total > 0 && query.page > 0) {
        this.query.update((q) => ({ ...q, page: Math.ceil(result.total / q.size) - 1 }));
        await this.load();
        return;
      }
      this.result.set(result);
      this.refreshFailed.set(false);
      this.status.set('ready');
    } catch (error) {
      if (id !== this.lastRequest) {
        return;
      }
      const code = asProblem(error)?.code;
      if (code === 'FORBIDDEN') {
        this.status.set('forbidden');
      } else if (
        code === 'VALIDATION_ERROR' &&
        this.status() !== 'ready' &&
        query !== DEFAULT_QUERY
      ) {
        // Una dirección con valores que la API no acepta: se arranca de cero.
        this.query.set(DEFAULT_QUERY);
        this.searchText.set('');
        this.showMore.set(false);
        await this.load();
      } else if (this.status() === 'ready') {
        this.refreshFailed.set(true);
      } else {
        this.status.set('error');
      }
    }
  }

  protected retry(): void {
    this.status.set('loading');
    void this.load();
  }

  /** Los del año que se está viendo; cada año se pide una sola vez. */
  protected async loadPeriods(): Promise<void> {
    const year = this.periodYear();
    this.periodsFailed.set(false);
    if (this.periodsByYear().has(year)) {
      return;
    }
    try {
      const periods = await this.periodsApi.periods(year);
      this.periodsByYear.update((years) => new Map(years).set(year, periods));
    } catch {
      if (year === this.periodYear()) {
        this.periodsFailed.set(true);
      }
    }
  }

  /** Cada lista por su lado: si una falla, las demás sirven igual. */
  protected async loadOptions(): Promise<void> {
    this.optionsFailed.set(false);
    const results = await Promise.allSettled([
      this.conceptsApi.list().then((concepts) => this.concepts.set(concepts)),
      this.disciplinesApi.list().then((disciplines) => this.disciplines.set(disciplines)),
      this.categoriesApi.list().then((categories) => this.categories.set(categories)),
    ]);
    this.optionsFailed.set(results.some((result) => result.status === 'rejected'));
  }

  // ---- Búsqueda y filtros ------------------------------------------------

  protected onSearch(value: string): void {
    this.searchText.set(value);
    this.cancelSearch();
    this.timer = setTimeout(() => {
      this.timer = null;
      if (value.trim() !== this.query().search.trim()) {
        this.change({ search: value });
      }
    }, SEARCH_DELAY_MS);
  }

  protected changeYear(delta: number): void {
    this.periodYear.update((year) => year + delta);
    void this.loadPeriods();
  }

  /** Destildar el último vuelve al mes actual: siempre hay un período elegido. */
  protected togglePeriod(id: number): void {
    const periodIds = toggle(this.selectedPeriodIds(), id);
    const onlyCurrent = periodIds.length === 1 && periodIds[0] === this.currentPeriodId();
    const next = onlyCurrent ? [] : periodIds;
    if (next.length || this.query().periodIds.length) {
      this.change({ periodIds: next });
    }
  }

  protected toggleStatus(status: ChargeStatus): void {
    this.change({ statuses: toggle(this.query().statuses, status) });
  }

  protected toggleConcept(id: number): void {
    this.change({ conceptIds: toggle(this.query().conceptIds, id) });
  }

  protected onDiscipline(value: string): void {
    this.change({ disciplineId: value === '' ? null : Number(value) });
  }

  protected onCategory(value: string): void {
    this.change({ categoryId: value === '' ? null : Number(value) });
  }

  /** Deja el tamaño de página como estaba. */
  protected clearFilters(): void {
    this.searchText.set('');
    this.change(NO_FILTERS);
  }

  /**
   * Cambiar lo que se busca o se filtra vuelve a la primera página. Lo que se
   * estaba escribiendo en el buscador se aplica junto, sin esperar.
   */
  private change(filters: Partial<Filters>): void {
    this.query.update((q) => ({ ...q, search: this.searchText(), ...filters, page: 0 }));
    void this.load();
  }

  private cancelSearch(): void {
    if (this.timer) {
      clearTimeout(this.timer);
      this.timer = null;
    }
  }

  // ---- Paginado ----------------------------------------------------------

  protected goTo(page: number): void {
    if (page < 0 || page >= this.pageCount() || page === this.query().page) {
      return;
    }
    this.query.update((q) => ({ ...q, page }));
    void this.load();
  }

  protected onSize(value: string): void {
    this.query.update((q) => ({ ...q, size: Number(value) as ChargePageSize, page: 0 }));
    void this.load();
  }

  // ---- Filas -------------------------------------------------------------

  /** Lo que decía al emitirse, sin el período ni lo que ya dice el título de la agrupación. */
  protected concept(charge: Charge): string {
    const concept = chargeConcept(charge);
    const { chargeType, discipline } = charge.group;
    if (chargeType === 'MEMBERSHIP') {
      return concept.replace(/^Cuota societaria - /, 'Categoría ');
    }
    const prefix = `${discipline?.name} - `;
    return discipline && concept.startsWith(prefix) ? concept.slice(prefix.length) : concept;
  }

  /**
   * A nombre de quién quedó, si no es el propio socio. Se comparan los nombres
   * porque el listado trae el id de socio de uno y el de persona del otro.
   */
  protected billedTo(charge: Charge): string | null {
    const name = formatPerson(charge.billedTo);
    return name === formatPerson(charge.member) ? null : name;
  }

  /** `05/08/2026 · Baja del socio`. */
  protected cancellation(charge: Charge): string {
    return [charge.cancelledOn && formatDate(charge.cancelledOn), charge.cancelledReason]
      .filter(Boolean)
      .join(' · ');
  }

  protected canCancel(charge: Charge): boolean {
    return this.canManage() && charge.status === 'PENDING' && !charge.inDebit;
  }

  protected cancel(charge: Charge): void {
    this.openMenu.set(null);
    this.cancelling.set({
      member: { memberNumber: charge.member.memberNumber, person: charge.member },
      charge: {
        id: charge.id,
        concept: chargeConcept(charge),
        period: shortPeriod(charge.period),
        amount: charge.amount,
      },
    });
  }

  protected closeCancelling(): void {
    this.cancelling.set(null);
  }

  // ---- Desplegables ------------------------------------------------------

  protected toggleMenu(menu: string): void {
    this.openMenu.update((open) => (open === menu ? null : menu));
  }

  /** Un clic fuera del desplegable abierto lo cierra. */
  protected onDocumentClick(event: MouseEvent): void {
    const menu = (event.target as Element | null)?.closest('[data-menu]');
    if (this.openMenu() && menu?.getAttribute('data-menu') !== this.openMenu()) {
      this.openMenu.set(null);
    }
  }

  ngOnDestroy(): void {
    this.cancelSearch();
  }
}

function toggle<T>(values: readonly T[], value: T): T[] {
  return values.includes(value) ? values.filter((v) => v !== value) : [...values, value];
}

/** Las activas primero y después las que ya no se usan, cada grupo por nombre. */
function named(
  items: readonly { id: number; name: string; isActive: boolean }[],
): CheckOption<number>[] {
  return [...items]
    .sort((a, b) => Number(b.isActive) - Number(a.isActive) || a.name.localeCompare(b.name, 'es'))
    .map((item) => ({ value: item.id, label: item.name + (item.isActive ? '' : ' (inactiva)') }));
}

function moreFilters(query: ChargeQuery): number {
  return [
    query.statuses.length > 0,
    query.conceptIds.length > 0,
    query.disciplineId !== null,
    query.categoryId !== null,
  ].filter(Boolean).length;
}

function groupKey(group: ChargeGroup): string {
  return `${group.chargeType}-${group.discipline?.id ?? ''}`;
}

function groupTitle(group: ChargeGroup): string {
  switch (group.chargeType) {
    case 'MEMBERSHIP':
      return 'Cuota societaria';
    case 'ACTIVITY':
      return `Actividades · ${group.discipline?.name}`;
    case 'OTHER':
      return 'Esporádicos';
  }
}

/** Por qué la suma no cierra a ojo. Si la agrupación sigue en otra página, no se sabe cuántos son. */
function cancelledNote(items: Charge[], complete: boolean): string | null {
  const cancelled = items.filter((charge) => charge.status === 'CANCELLED').length;
  if (cancelled === 0) {
    return null;
  }
  if (!complete) {
    return 'Los anulados no suman';
  }
  return cancelled === 1 ? '1 anulado no suma' : `${cancelled} anulados no suman`;
}

function elsewhereNote(count: number): string {
  if (count === 0) {
    return 'Solo anulados, en otra página';
  }
  return count === 1 ? '1 cargo en otra página' : `${COUNT.format(count)} cargos en otra página`;
}

/** Los ids de una lista separada por comas; lo que no es un id se ignora. */
function ids(text: string | null): number[] {
  const values = (text ?? '').split(',').map(Number);
  return [...new Set(values.filter((id) => Number.isInteger(id) && id > 0))];
}

/** Lo pedido, leído de la dirección; lo que falta o no se entiende queda como siempre. */
function fromParams(params: ParamMap): ChargeQuery {
  const statuses = (params.get('estados') ?? '').split(',');
  const page = Number(params.get('pagina'));
  const size = Number(params.get('porPagina'));
  return {
    search: params.get('buscar') ?? '',
    periodIds: ids(params.get('periodos')),
    statuses: STATUS_OPTIONS.map((option) => option.value).filter((s) => statuses.includes(s)),
    conceptIds: ids(params.get('conceptos')),
    disciplineId: ids(params.get('disciplina'))[0] ?? null,
    categoryId: ids(params.get('categoria'))[0] ?? null,
    page: Number.isInteger(page) && page > 1 ? page - 1 : 0,
    size: CHARGE_PAGE_SIZES.includes(size as ChargePageSize)
      ? (size as ChargePageSize)
      : DEFAULT_QUERY.size,
  };
}

/** Solo lo que no es el valor de siempre, para que la dirección quede corta. */
function toParams(query: ChargeQuery): Record<string, string | null> {
  return {
    buscar: query.search.trim() || null,
    periodos: query.periodIds.join(',') || null,
    estados: query.statuses.join(',') || null,
    conceptos: query.conceptIds.join(',') || null,
    disciplina: query.disciplineId !== null ? String(query.disciplineId) : null,
    categoria: query.categoryId !== null ? String(query.categoryId) : null,
    pagina: query.page > 0 ? String(query.page + 1) : null,
    porPagina: query.size !== DEFAULT_QUERY.size ? String(query.size) : null,
  };
}
