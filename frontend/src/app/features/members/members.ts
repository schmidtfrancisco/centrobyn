import { Component, OnDestroy, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, ParamMap, Router, RouterLink } from '@angular/router';
import {
  LucideArrowDown,
  LucideArrowUp,
  LucideArrowUpDown,
  LucideChevronDown,
  LucideChevronLeft,
  LucideChevronRight,
  LucideChevronUp,
  LucideCircleCheck,
  LucideCircleX,
  LucideDownload,
  LucideFileSpreadsheet,
  LucideFileText,
  LucideFunnelX,
  LucideList,
  LucideLoaderCircle,
  LucidePower,
  LucideRotateCcw,
  LucideSearch,
  LucideSearchX,
  LucideShieldX,
  LucideSlidersHorizontal,
  LucideUserPlus,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import {
  formatDocument,
  formatDocumentNumber,
  formatPerson,
  memberNumberDigits,
} from '../../shared/format/person';
import {
  MemberCategoriesService,
  MemberCategory,
} from '../member-categories/member-categories.service';
import {
  ExportedFile,
  MEMBER_PAGE_SIZES,
  MemberExportFormat,
  MemberListItem,
  MemberListQuery,
  MemberPageSize,
  MemberSort,
  MemberStatusFilter,
  MembersService,
} from './members.service';

/** Espera después de la última tecla antes de buscar. */
export const SEARCH_DELAY_MS = 250;

/** Los filtros que «Limpiar filtros» deja: sin búsqueda, solo activos, todas las categorías. */
type Filters = Pick<MemberListQuery, 'search' | 'status' | 'categoryId'>;
const NO_FILTERS: Filters = { search: '', status: 'ACTIVE', categoryId: null };

const DEFAULT_QUERY: MemberListQuery = {
  ...NO_FILTERS,
  sort: 'name',
  direction: 'asc',
  page: 0,
  size: MEMBER_PAGE_SIZES[0],
};

export const STATUS_OPTIONS: { value: MemberStatusFilter; label: string }[] = [
  { value: 'ACTIVE', label: 'Activo' },
  { value: 'INACTIVE', label: 'Inactivo' },
  { value: 'ALL', label: 'Todos' },
];

const SORTS: MemberSort[] = ['memberNumber', 'name', 'documentNumber', 'category', 'status'];

/** Columnas de la grilla, en orden. */
const COLUMNS: { sort: MemberSort; label: string; align?: 'end'; indent?: boolean }[] = [
  { sort: 'memberNumber', label: 'N° de socio' },
  { sort: 'name', label: 'Apellido y nombre', indent: true },
  { sort: 'documentNumber', label: 'DNI', align: 'end' },
  { sort: 'category', label: 'Categoría', indent: true },
  { sort: 'status', label: 'Estado' },
];

/** Un botón de página o un salto (`…`) entre páginas lejanas. */
type PageLink = number | 'gap';

const EXPORT_LABELS: Record<MemberExportFormat, string> = { pdf: 'PDF', xlsx: 'Excel' };

/** Una exportación que no salió; `retry` repite la misma, si tiene sentido. */
interface ExportFailure {
  message: string;
  retry: { query: MemberListQuery; format: MemberExportFormat } | null;
}

const COUNT = new Intl.NumberFormat('es-AR');

/**
 * Listado de socios (US-2): buscar por nombre, documento o número de socio,
 * filtrar por estado y categoría, ordenar por cualquier columna y paginar.
 * Lo pedido queda en la dirección, así al volver de la ficha se ve lo mismo.
 * Cada fila abre la ficha del socio. «Exportar» (US-11) descarga todos los socios
 * que coinciden, no solo los de la página.
 */
@Component({
  selector: 'app-members',
  imports: [
    RouterLink,
    LucideArrowDown,
    LucideArrowUp,
    LucideArrowUpDown,
    LucideChevronDown,
    LucideChevronLeft,
    LucideChevronRight,
    LucideChevronUp,
    LucideCircleCheck,
    LucideCircleX,
    LucideDownload,
    LucideFileSpreadsheet,
    LucideFileText,
    LucideFunnelX,
    LucideList,
    LucideLoaderCircle,
    LucidePower,
    LucideRotateCcw,
    LucideSearch,
    LucideSearchX,
    LucideShieldX,
    LucideSlidersHorizontal,
    LucideUserPlus,
    LucideX,
  ],
  templateUrl: './members.html',
  host: {
    class: 'flex flex-1 flex-col gap-6',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'exportOpen.set(false)',
  },
})
export class Members implements OnDestroy {
  private readonly api = inject(MembersService);
  private readonly categoriesApi = inject(MemberCategoriesService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly pageSizes = MEMBER_PAGE_SIZES;
  protected readonly statusOptions = STATUS_OPTIONS;
  protected readonly columns = COLUMNS;
  protected readonly formatPerson = formatPerson;
  protected readonly memberNumberDigits = memberNumberDigits;
  protected readonly formatCount = (value: number) => COUNT.format(value);

  /** Lo que se pidió por última vez; la búsqueda cambia después de la espera, no con cada tecla. */
  protected readonly query = signal<MemberListQuery>(DEFAULT_QUERY);
  /** Lo que está escrito en el buscador. */
  protected readonly searchText = signal('');

  protected readonly status = signal<'loading' | 'ready' | 'error' | 'forbidden'>('loading');
  protected readonly items = signal<MemberListItem[]>([]);
  protected readonly total = signal(0);
  /** La página pedida después de la primera falló: se sigue viendo la anterior. */
  protected readonly refreshFailed = signal(false);

  /** Activas primero y después las que ya no se usan, cada grupo por nombre. */
  protected readonly categories = signal<MemberCategory[]>([]);
  protected readonly categoriesFailed = signal(false);

  protected readonly showMore = signal(false);
  protected readonly exportOpen = signal(false);
  protected readonly exportLabels = EXPORT_LABELS;
  /** El formato que se está generando; mientras tanto no se puede pedir otro. */
  protected readonly exporting = signal<MemberExportFormat | null>(null);
  protected readonly exportFailure = signal<ExportFailure | null>(null);

  protected readonly hasFilters = computed(() => {
    const q = this.query();
    return (
      this.searchText().trim() !== '' || q.status !== NO_FILTERS.status || q.categoryId !== null
    );
  });

  /** Cuántos filtros de «Más filtros» están puestos. */
  protected readonly moreCount = computed(() => (this.query().categoryId !== null ? 1 : 0));

  protected readonly pageCount = computed(() =>
    Math.max(1, Math.ceil(this.total() / this.query().size)),
  );

  /** «Mostrando 26–50 de 132». */
  protected readonly range = computed(() => {
    const { page, size } = this.query();
    const from = this.total() === 0 ? 0 : page * size + 1;
    const to = Math.min(this.total(), (page + 1) * size);
    return { from, to };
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

  /** Para el mensaje de «sin resultados»: lo que se buscó y con qué filtros. */
  protected readonly emptyDescription = computed(() => {
    const q = this.query();
    const status = STATUS_OPTIONS.find((o) => o.value === q.status)!.label;
    const category = this.categories().find((c) => c.id === q.categoryId)?.name ?? null;
    const filters =
      q.status === 'ALL'
        ? category
          ? `con categoría ${category}`
          : ''
        : `con estado ${status}` + (category ? ` y categoría ${category}` : '');
    const search = q.search.trim();
    if (search) {
      return { search, filters };
    }
    return { search: null, filters };
  });

  private timer: ReturnType<typeof setTimeout> | null = null;
  /** Solo vale la respuesta del último pedido. */
  private lastRequest = 0;

  constructor() {
    const query = fromParams(this.route.snapshot.queryParamMap);
    this.query.set(query);
    this.searchText.set(query.search);
    this.showMore.set(query.categoryId !== null);
    void this.load();
    void this.loadCategories();
  }

  // ---- Carga -------------------------------------------------------------

  /**
   * Deja los filtros en la dirección. Solo navega si cambiaron: al entrar a la
   * pantalla la dirección ya los tiene, y navegar en medio de esa navegación la
   * cancela (el menú y la miga de pan quedarían en la pantalla anterior).
   */
  private syncUrl(query: MemberListQuery): void {
    const params = toParams(query);
    const current = this.route.snapshot.queryParamMap;
    const changed = Object.entries(params).some(([key, value]) => current.get(key) !== value);
    if (!changed) {
      return;
    }
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: params,
      replaceUrl: true,
    });
  }

  private async load(): Promise<void> {
    this.cancelSearch();
    const id = ++this.lastRequest;
    const query = this.query();
    this.syncUrl(query);
    try {
      const result = await this.api.list(query);
      if (id !== this.lastRequest) {
        return;
      }
      // Si la página quedó vacía (por ejemplo, venía de la dirección), se va a la última que tiene socios.
      if (result.items.length === 0 && result.total > 0 && query.page > 0) {
        this.query.update((q) => ({ ...q, page: Math.ceil(result.total / q.size) - 1 }));
        await this.load();
        return;
      }
      this.items.set(result.items);
      this.total.set(result.total);
      this.refreshFailed.set(false);
      this.status.set('ready');
    } catch (error) {
      if (id !== this.lastRequest) {
        return;
      }
      const problem = asProblem(error);
      if (problem?.code === 'FORBIDDEN') {
        this.status.set('forbidden');
      } else if (problem?.code === 'VALIDATION_ERROR' && this.status() !== 'ready') {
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

  private async loadCategories(): Promise<void> {
    try {
      const categories = await this.categoriesApi.list();
      const byName = (a: MemberCategory, b: MemberCategory) => a.name.localeCompare(b.name, 'es');
      this.categories.set([
        ...categories.filter((c) => c.isActive).sort(byName),
        ...categories.filter((c) => !c.isActive).sort(byName),
      ]);
      this.categoriesFailed.set(false);
    } catch {
      this.categoriesFailed.set(true);
    }
  }

  protected retry(): void {
    this.status.set('loading');
    void this.load();
  }

  // ---- Búsqueda y filtros ------------------------------------------------

  /** Cada búsqueda vuelve a la primera página. */
  protected onSearch(value: string): void {
    this.searchText.set(value);
    this.cancelSearch();
    this.timer = setTimeout(() => {
      this.timer = null;
      if (value.trim() === this.query().search.trim()) {
        return;
      }
      this.change({ search: value });
    }, SEARCH_DELAY_MS);
  }

  protected onStatus(value: string): void {
    this.change({ status: value as MemberStatusFilter });
  }

  protected onCategory(value: string): void {
    this.change({ categoryId: value === '' ? null : Number(value) });
  }

  /** Si las categorías no se habían podido cargar, se piden de nuevo al abrir el filtro. */
  protected onCategoriesFocus(): void {
    if (this.categoriesFailed()) {
      void this.loadCategories();
    }
  }

  /** Deja el orden y el tamaño de página como estaban. */
  protected clearFilters(): void {
    this.searchText.set('');
    this.change(NO_FILTERS);
  }

  /** Cambiar lo que se busca o se filtra vuelve a la primera página. */
  private change(filters: Partial<Filters>): void {
    this.query.update((q) => ({ ...q, ...filters, page: 0 }));
    void this.load();
  }

  // ---- Orden -------------------------------------------------------------

  /** La misma columna da vuelta el sentido; otra arranca ascendente. */
  protected sortBy(sort: MemberSort): void {
    this.query.update((q) => ({
      ...q,
      sort,
      direction: q.sort === sort && q.direction === 'asc' ? 'desc' : 'asc',
      page: 0,
    }));
    void this.load();
  }

  protected ariaSort(sort: MemberSort): 'ascending' | 'descending' | 'none' {
    const q = this.query();
    if (q.sort !== sort) {
      return 'none';
    }
    return q.direction === 'asc' ? 'ascending' : 'descending';
  }

  // ---- Paginado ----------------------------------------------------------

  protected goTo(page: number): void {
    if (page < 0 || page >= this.pageCount() || page === this.query().page) {
      return;
    }
    this.query.update((q) => ({ ...q, page }));
    void this.load();
  }

  /** Otro tamaño de página vuelve a la primera. */
  protected onSize(value: string): void {
    this.query.update((q) => ({ ...q, size: Number(value) as MemberPageSize, page: 0 }));
    void this.load();
  }

  // ---- Filas -------------------------------------------------------------

  /** En la columna DNI, el tipo solo se aclara si no es DNI. */
  protected document(item: MemberListItem): string | null {
    if (!item.documentNumber) {
      return null;
    }
    return item.documentType && item.documentType !== 'DNI'
      ? formatDocument(item.documentType, item.documentNumber)
      : formatDocumentNumber(item.documentNumber);
  }

  // ---- Exportar ----------------------------------------------------------

  /** Un clic fuera del menú «Exportar» lo cierra. */
  protected onDocumentClick(event: MouseEvent): void {
    if (!this.exportOpen()) {
      return;
    }
    const target = event.target as Element | null;
    if (!target?.closest('[data-export-menu]')) {
      this.exportOpen.set(false);
    }
  }

  protected onExport(format: MemberExportFormat): void {
    this.exportOpen.set(false);
    // Lo escrito en el buscador se aplica ya, sin esperar, para exportar lo que se ve pedido.
    if (this.searchText().trim() !== this.query().search.trim()) {
      this.change({ search: this.searchText() });
    }
    void this.export(this.query(), format);
  }

  protected async export(query: MemberListQuery, format: MemberExportFormat): Promise<void> {
    if (this.exporting()) {
      return;
    }
    this.exporting.set(format);
    this.exportFailure.set(null);
    try {
      const file = await this.api.exportList(query, format);
      download(file);
    } catch (error) {
      const code = asProblem(error)?.code;
      if (code === 'FORBIDDEN') {
        this.status.set('forbidden');
      } else if (code === 'NOTHING_TO_EXPORT') {
        // Los socios cambiaron desde que se cargó el listado.
        this.exportFailure.set({
          message: 'No hay socios para exportar: ningún socio coincide con los filtros aplicados.',
          retry: null,
        });
        void this.load();
      } else {
        this.exportFailure.set({
          message: `No se pudo generar el archivo ${EXPORT_LABELS[format]}. No se descargó nada; podés volver a intentar.`,
          retry: { query, format },
        });
      }
    } finally {
      this.exporting.set(null);
    }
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

/** Descarga el archivo con su nombre, como si se hubiera tocado un link. */
function download(file: ExportedFile): void {
  const url = URL.createObjectURL(file.content);
  const link = document.createElement('a');
  link.href = url;
  link.download = file.name;
  document.body.append(link);
  link.click();
  link.remove();
  // Se libera después: algunos navegadores empiezan la descarga un instante más tarde.
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
}

/** Lo pedido, leído de la dirección; lo que falta o no se entiende queda como siempre. */
function fromParams(params: ParamMap): MemberListQuery {
  const status = params.get('estado');
  const sort = params.get('orden');
  const categoryId = Number(params.get('categoria'));
  const page = Number(params.get('pagina'));
  const size = Number(params.get('porPagina'));
  return {
    search: params.get('buscar') ?? '',
    status: STATUS_OPTIONS.some((o) => o.value === status)
      ? (status as MemberStatusFilter)
      : DEFAULT_QUERY.status,
    categoryId: params.has('categoria') && Number.isInteger(categoryId) ? categoryId : null,
    sort: SORTS.includes(sort as MemberSort) ? (sort as MemberSort) : DEFAULT_QUERY.sort,
    direction: params.get('sentido') === 'desc' ? 'desc' : 'asc',
    page: Number.isInteger(page) && page > 1 ? page - 1 : 0,
    size: MEMBER_PAGE_SIZES.includes(size as MemberPageSize)
      ? (size as MemberPageSize)
      : DEFAULT_QUERY.size,
  };
}

/** Solo lo que no es el valor de siempre, para que la dirección quede corta. */
function toParams(query: MemberListQuery): Record<string, string | null> {
  return {
    buscar: query.search.trim() || null,
    estado: query.status !== DEFAULT_QUERY.status ? query.status : null,
    categoria: query.categoryId !== null ? String(query.categoryId) : null,
    orden: query.sort !== DEFAULT_QUERY.sort ? query.sort : null,
    sentido: query.direction !== DEFAULT_QUERY.direction ? query.direction : null,
    pagina: query.page > 0 ? String(query.page + 1) : null,
    porPagina: query.size !== DEFAULT_QUERY.size ? String(query.size) : null,
  };
}
