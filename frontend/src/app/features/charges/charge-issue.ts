import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import {
  LucideBadgeDollarSign,
  LucideCheck,
  LucideChevronDown,
  LucideCircleCheck,
  LucideCircleX,
  LucideFilePlus,
  LucideFileText,
  LucideInfo,
  LucideLoaderCircle,
  LucideRefreshCw,
  LucideRepeat,
  LucideRotateCcw,
  LucideSearch,
  LucideSearchX,
  LucideTriangleAlert,
  LucideUserX,
  LucideX,
} from '@lucide/angular';
import { problemCode } from '../../core/api/api-problem';
import { DateField } from '../../shared/date-field/date-field';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { FieldError } from '../../shared/field-error/field-error';
import { formatDate, monthName, parseDate, todayIso } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { formatMemberNumber, formatPerson } from '../../shared/format/person';
import { MemberPicker } from '../enrollments/member-picker';
import { MemberEnrollment, MemberEnrollmentsService } from '../members/member-enrollments.service';
import { MemberProfile, MembersService } from '../members/members.service';
import {
  FORBIDDEN,
  Rejection,
  UNAVAILABLE_LABELS,
  ZERO_PRICE,
  rejectionOf,
  yearNotOpen,
} from './charge-issue-messages';
import {
  BillingPeriod,
  ChargeIssueService,
  ChargePreview,
  ConceptOption,
  GroupOption,
  IssuedCharge,
  UnavailableReason,
} from './charge-issue.service';

/** El primer año que admite un período de facturación. */
const FIRST_YEAR = 2000;

/** Una columna de la previa: un concepto seleccionado. */
interface Column {
  key: string;
  title: string;
  subtitle: string;
  icon: { key: string; color: string } | null;
  concept: ConceptOption;
  /** `null` en la cuota; `undefined` en un esporádico, que se emite en cualquier mes. */
  enrollmentId: number | null | undefined;
}

interface Cell {
  key: string;
  /** Por qué no se emite en ese mes; `null` si se emite. */
  reason: UnavailableReason | null;
  /** `null` si no tiene precio vigente. */
  amount: number | null;
}

/** `2026`, `9` → `2026-09`. */
function monthKey(year: number, month: number): string {
  return `${year}-${String(month).padStart(2, '0')}`;
}

function normalize(text: string): string {
  return text
    .normalize('NFD')
    .replace(/\p{Diacritic}/gu, '')
    .toLowerCase();
}

/**
 * Emitir cargos a un socio (US-48): se eligen el socio, los meses y los
 * conceptos, y la previa muestra mes por mes lo que se va a emitir. Con
 * `?socio=` (desde la ficha) el socio viene elegido y no se cambia. Lo que no
 * se puede emitir en cada mes lo dice el servidor, que además vuelve a resolver
 * todo al confirmar.
 */
@Component({
  selector: 'app-charge-issue',
  imports: [
    NgTemplateOutlet,
    RouterLink,
    DateField,
    DisciplineIcon,
    FieldError,
    MemberPicker,
    LucideBadgeDollarSign,
    LucideCheck,
    LucideChevronDown,
    LucideCircleCheck,
    LucideCircleX,
    LucideFilePlus,
    LucideFileText,
    LucideInfo,
    LucideLoaderCircle,
    LucideRefreshCw,
    LucideRepeat,
    LucideRotateCcw,
    LucideSearch,
    LucideSearchX,
    LucideTriangleAlert,
    LucideUserX,
    LucideX,
  ],
  templateUrl: './charge-issue.html',
  host: { class: 'flex flex-1 flex-col gap-6 short:gap-4' },
})
export class ChargeIssue {
  private readonly api = inject(ChargeIssueService);
  private readonly membersApi = inject(MembersService);
  private readonly enrollmentsApi = inject(MemberEnrollmentsService);
  private readonly router = inject(Router);

  protected readonly currentYear = Number(todayIso().slice(0, 4));
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPerson = formatPerson;
  protected readonly formatMemberNumber = formatMemberNumber;
  protected readonly unavailableLabels = UNAVAILABLE_LABELS;
  protected readonly forbiddenMessage = FORBIDDEN;
  protected readonly zeroPriceMessage = ZERO_PRICE;

  protected readonly forbidden = signal(false);

  // ---- Socio -----------------------------------------------------------------

  /** Se llegó desde la ficha: el socio no se cambia. */
  protected readonly fromProfile = signal(false);
  protected readonly member = signal<MemberProfile | null>(null);
  protected readonly memberStatus = signal<'idle' | 'loading' | 'error' | 'not-found'>('idle');
  /** El que se intentó cargar, para reintentar. */
  private requestedMember = '';
  /** Las inscripciones traen el ícono y el color de la disciplina. */
  private readonly enrollments = signal<MemberEnrollment[]>([]);

  /** Hay socio y se le pueden emitir cargos. */
  protected readonly ready = computed(() => this.member()?.status === 'ACTIVE');

  // ---- Meses -----------------------------------------------------------------

  protected readonly year = signal(this.currentYear);
  private readonly periodsByYear = signal<
    Record<number, BillingPeriod[] | 'loading' | 'error' | undefined>
  >({});
  /** Como `AAAA-MM`, en orden. Pueden ser de más de un año. */
  protected readonly selectedMonths = signal<string[]>([]);

  /** Desde el año en que ingresó hasta el que viene. */
  protected readonly years = computed(() => {
    const joined = Number(this.member()?.joinedOn.slice(0, 4) ?? this.currentYear);
    const first = Math.min(Math.max(joined, FIRST_YEAR), this.currentYear);
    return Array.from({ length: this.currentYear + 2 - first }, (_, i) => first + i);
  });

  protected readonly yearStatus = computed<'loading' | 'error' | 'closed' | 'open'>(() => {
    const periods = this.periodsByYear()[this.year()];
    if (periods === undefined || periods === 'loading') {
      return 'loading';
    }
    if (periods === 'error') {
      return 'error';
    }
    return periods.length === 0 ? 'closed' : 'open';
  });
  protected readonly yearClosedMessage = computed(() => yearNotOpen(this.year()));

  protected readonly months = computed(() => {
    const year = this.year();
    const periods = this.periodsByYear()[year];
    const open = new Set(Array.isArray(periods) ? periods.map((period) => period.month) : []);
    const joined = this.member()?.joinedOn.slice(0, 7) ?? '';
    const selected = new Set(this.selectedMonths());
    return Array.from({ length: 12 }, (_, i) => {
      const key = monthKey(year, i + 1);
      const beforeJoined = key < joined;
      return {
        key,
        name: monthName(i + 1),
        selected: selected.has(key),
        beforeJoined,
        disabled: !this.ready() || !open.has(i + 1) || beforeJoined,
      };
    });
  });
  protected readonly someBeforeJoined = computed(
    () => this.ready() && this.months().some((month) => month.beforeJoined),
  );
  protected readonly canSelectYear = computed(() => this.months().some((month) => !month.disabled));

  /** «2 meses seleccionados»; si alguno es de otro año, lo aclara porque no está a la vista. */
  protected readonly monthsLabel = computed(() => {
    const months = this.selectedMonths();
    if (months.length === 0) {
      return 'Ningún mes seleccionado';
    }
    const hidden = months.filter((month) => !month.startsWith(`${this.year()}-`)).length;
    const total =
      months.length === 1 ? '1 mes seleccionado' : `${months.length} meses seleccionados`;
    return hidden ? `${total} · ${hidden} de otro año` : total;
  });

  // ---- Previa del servidor -----------------------------------------------------

  protected readonly preview = signal<ChargePreview | null>(null);
  protected readonly previewStatus = signal<'idle' | 'loading' | 'ready' | 'error'>('idle');
  /** Solo vale la última carga. */
  private lastPreviewLoad = 0;
  private lastMemberLoad = 0;

  // ---- Conceptos -----------------------------------------------------------------

  /** Todo viene elegido, salvo los esporádicos: se guarda solo lo que cambió el usuario. */
  private readonly membershipOn = signal(true);
  private readonly groupChoices = signal<Record<number, { on: boolean; conceptId: number | null }>>(
    {},
  );
  private readonly chosenOthers = signal<ReadonlySet<number>>(new Set());
  protected readonly otherSearch = signal('');

  protected readonly membershipItem = computed(() => {
    const preview = this.preview();
    const category = this.member()?.category.name ?? '';
    const concept = preview?.membership?.concept ?? null;
    let blocked: string | null;
    if (!concept) {
      blocked = 'La categoría no tiene cuota societaria';
    } else if (concept.currentPrice === 0) {
      blocked = `Socio ${category.toLowerCase()}: no paga cuota`;
    } else {
      blocked = this.blockedInEveryMonth(null);
    }
    return { category, concept, blocked, checked: blocked === null && this.membershipOn() };
  });

  protected readonly groupItems = computed(() =>
    (this.preview()?.groups ?? []).map((option) => {
      const choice = this.groupChoices()[option.enrollmentId];
      const conceptId = choice?.conceptId ?? option.proposedConceptId;
      const concept = option.concepts.find((c) => c.id === conceptId) ?? null;
      /** Con los meses libres se puede elegir otro concepto, aunque el actual no sirva. */
      const monthsBlocked = this.blockedInEveryMonth(option.enrollmentId);
      let blocked = monthsBlocked;
      if (blocked === null && option.concepts.length === 0) {
        blocked = 'El grupo no tiene conceptos activos';
      } else if (blocked === null && concept?.currentPrice === 0) {
        blocked = ZERO_PRICE;
      }
      const discipline = this.enrollments().find((e) => e.id === option.enrollmentId)?.group
        .discipline;
      return {
        option,
        name: `${option.group.discipline.name} · ${option.group.name}`,
        icon: discipline ? { key: discipline.icon, color: discipline.colorHex } : null,
        concept,
        monthsBlocked,
        blocked,
        checked: blocked === null && concept !== null && (choice?.on ?? true),
      };
    }),
  );

  protected readonly otherItems = computed(() => {
    const search = normalize(this.otherSearch().trim());
    return (this.preview()?.others ?? [])
      .filter((concept) => normalize(concept.name ?? '').includes(search))
      .map((concept) => ({
        concept,
        blocked: concept.currentPrice === 0,
        checked: this.isOtherSelected(concept),
      }));
  });

  // ---- Detalle de lo que se va a emitir ------------------------------------------

  protected readonly columns = computed<Column[]>(() => {
    const columns: Column[] = [];
    const membership = this.membershipItem();
    if (membership.checked && membership.concept) {
      columns.push({
        key: 'membership',
        title: 'Cuota societaria',
        subtitle: membership.category,
        icon: null,
        concept: membership.concept,
        enrollmentId: null,
      });
    }
    for (const item of this.groupItems()) {
      if (item.checked && item.concept) {
        columns.push({
          key: `group-${item.option.enrollmentId}`,
          title: item.name,
          subtitle: item.concept.name ?? 'General',
          icon: item.icon,
          concept: item.concept,
          enrollmentId: item.option.enrollmentId,
        });
      }
    }
    for (const concept of this.preview()?.others ?? []) {
      if (this.isOtherSelected(concept)) {
        columns.push({
          key: `other-${concept.id}`,
          title: concept.name ?? '',
          subtitle: 'Esporádico',
          icon: null,
          concept,
          enrollmentId: undefined,
        });
      }
    }
    return columns;
  });

  protected readonly rows = computed(() =>
    (this.preview()?.periods ?? []).map((period) => {
      const cells = this.columns().map<Cell>((column) => ({
        key: column.key,
        reason:
          column.enrollmentId === undefined
            ? null
            : (period.unavailable.find((u) => u.enrollmentId === column.enrollmentId)?.reason ??
              null),
        amount: column.concept.currentPrice,
      }));
      return {
        key: monthKey(period.year, period.month),
        label: `${monthName(period.month)} ${period.year}`,
        cells,
        total: this.sum(cells),
      };
    }),
  );
  protected readonly columnTotals = computed(() =>
    this.columns().map((_, i) => this.sum(this.rows().map((row) => row.cells[i]))),
  );
  protected readonly total = computed(() => this.rows().reduce((sum, row) => sum + row.total, 0));
  private readonly chargeCount = computed(
    () => this.rows().flatMap((row) => row.cells.filter((cell) => cell.reason === null)).length,
  );
  protected readonly hasPreview = computed(
    () => this.rows().length > 0 && this.columns().length > 0,
  );
  private readonly reasons = computed(
    () => new Set(this.rows().flatMap((row) => row.cells.map((cell) => cell.reason))),
  );
  protected readonly omittedNote = computed(() => {
    const reasons = this.reasons();
    if (reasons.has('NOT_BILLED_MONTH') || reasons.has('OUTSIDE_ENROLLMENT')) {
      return 'Lo que no corresponde emitir en un mes se omite.';
    }
    return reasons.has('ALREADY_ISSUED') ? 'Los cargos ya emitidos se omiten.' : null;
  });
  /** Algo que se va a emitir no tiene precio: el servidor lo va a rechazar. */
  protected readonly missingPrice = computed(() =>
    this.rows().some((row) => row.cells.some((c) => c.reason === null && c.amount === null)),
  );
  protected readonly summary = computed(() => {
    const months = this.rows().length;
    const concepts = this.columns().length;
    return `${months} ${months === 1 ? 'mes' : 'meses'} · ${concepts} ${concepts === 1 ? 'concepto' : 'conceptos'} · `;
  });

  // ---- Vencimiento propio ----------------------------------------------------------

  /** `null`: el propuesto. */
  private readonly editedDueDate = signal<string | null>(null);
  private readonly pastDue = computed(() =>
    (this.preview()?.periods ?? []).filter((period) => period.isPastDue),
  );
  protected readonly hasPastDue = computed(() => this.pastDue().length > 0);
  protected readonly dueDate = computed(() => {
    const preview = this.preview();
    if (!preview || !this.hasPastDue()) {
      return '';
    }
    return this.editedDueDate() ?? formatDate(preview.proposedDueDate);
  });
  protected readonly dueDateError = computed(() =>
    this.hasPastDue() && parseDate(this.dueDate()) === 'invalid'
      ? 'Ingresá una fecha válida (DD/MM/AAAA).'
      : null,
  );
  protected readonly dueDateHelp = computed(() => {
    if (!this.hasPastDue()) {
      return 'Cada cargo vence en la fecha de su período.';
    }
    const months = this.pastDue()
      .map((period) => `${monthName(period.month)} ${period.year}`)
      .join(', ');
    return this.dueDate().trim()
      ? `Se usa solo para los meses que ya vencieron: ${months}.`
      : `Sin una fecha, salen ya vencidos: ${months}.`;
  });

  // ---- Confirmar ---------------------------------------------------------------------

  protected readonly saving = signal(false);
  protected readonly failure = signal<Rejection | null>(null);
  protected readonly issued = signal<IssuedCharge[] | null>(null);
  protected readonly issuedTotal = computed(() =>
    (this.issued() ?? []).reduce((sum, charge) => sum + charge.amount, 0),
  );
  protected readonly canConfirm = computed(
    () =>
      this.ready() &&
      this.previewStatus() === 'ready' &&
      this.chargeCount() > 0 &&
      !this.dueDateError() &&
      !this.saving(),
  );
  /** Qué falta para poder confirmar. */
  protected readonly pendingHint = computed(() => {
    if (!this.member()) {
      return 'Elegí un socio, al menos un mes y un concepto.';
    }
    if (!this.ready() || this.previewStatus() !== 'ready') {
      return null;
    }
    if (this.selectedMonths().length === 0) {
      return 'Elegí al menos un mes.';
    }
    if (this.columns().length === 0) {
      return 'Elegí al menos un concepto.';
    }
    return this.chargeCount() === 0 ? 'No queda nada para emitir en los meses elegidos.' : null;
  });

  constructor() {
    void this.loadYear(this.currentYear);
    const memberId = inject(ActivatedRoute).snapshot.queryParamMap.get('socio');
    if (memberId) {
      this.fromProfile.set(true);
      void this.loadMember(memberId);
    }
  }

  // ---- Socio -----------------------------------------------------------------

  protected async loadMember(id: string | number): Promise<void> {
    const load = ++this.lastMemberLoad;
    this.requestedMember = String(id);
    this.memberStatus.set('loading');
    try {
      const member = await this.membersApi.profile(this.requestedMember);
      if (load !== this.lastMemberLoad) {
        return;
      }
      this.member.set(member);
      this.memberStatus.set('idle');
      if (member.status === 'ACTIVE') {
        void this.loadPreview();
        void this.loadIcons(load, member.id);
      }
    } catch (error) {
      if (load !== this.lastMemberLoad) {
        return;
      }
      switch (problemCode(error)) {
        case 'FORBIDDEN':
          this.forbidden.set(true);
          break;
        case 'MEMBER_NOT_FOUND':
        // La dirección no tiene un número de ficha válido (`?socio=abc`).
        case 'VALIDATION_ERROR':
          // Se puede buscar a otro.
          this.fromProfile.set(false);
          this.memberStatus.set('not-found');
          break;
        default:
          this.memberStatus.set('error');
      }
    }
  }

  protected retryMember(): void {
    void this.loadMember(this.requestedMember);
  }

  /** Si falla, los grupos se ven sin ícono. */
  private async loadIcons(load: number, memberId: number): Promise<void> {
    try {
      const enrollments = await this.enrollmentsApi.list(memberId, false);
      if (load === this.lastMemberLoad) {
        this.enrollments.set(enrollments);
      }
    } catch {
      // Es solo decorativo.
    }
  }

  protected changeMember(): void {
    this.lastMemberLoad++;
    this.member.set(null);
    this.memberStatus.set('idle');
    this.enrollments.set([]);
    this.year.set(this.currentYear);
    this.clearSelection();
    this.preview.set(null);
    this.previewStatus.set('idle');
    this.lastPreviewLoad++;
  }

  private clearSelection(): void {
    this.selectedMonths.set([]);
    this.membershipOn.set(true);
    this.groupChoices.set({});
    this.chosenOthers.set(new Set());
    this.otherSearch.set('');
    this.editedDueDate.set(null);
    this.failure.set(null);
  }

  // ---- Meses -----------------------------------------------------------------

  protected selectYear(year: number): void {
    this.year.set(year);
    if (!Array.isArray(this.periodsByYear()[year])) {
      void this.loadYear(year);
    }
  }

  protected async loadYear(year: number): Promise<void> {
    const store = (value: BillingPeriod[] | 'loading' | 'error') =>
      this.periodsByYear.update((periods) => ({ ...periods, [year]: value }));
    store('loading');
    try {
      store(await this.api.periods(year));
    } catch (error) {
      if (problemCode(error) === 'FORBIDDEN') {
        this.forbidden.set(true);
      }
      store('error');
    }
  }

  protected toggleMonth(key: string): void {
    const months = this.selectedMonths();
    this.setMonths(
      months.includes(key) ? months.filter((month) => month !== key) : [...months, key],
    );
  }

  protected selectWholeYear(): void {
    const available = this.months()
      .filter((month) => !month.disabled)
      .map((month) => month.key);
    this.setMonths([...new Set([...this.selectedMonths(), ...available])]);
  }

  protected clearMonths(): void {
    this.setMonths([]);
  }

  private setMonths(months: string[]): void {
    this.selectedMonths.set([...months].sort());
    this.failure.set(null);
    void this.loadPreview();
  }

  /** Mientras carga queda a la vista lo anterior, pero no se puede confirmar. */
  protected async loadPreview(): Promise<void> {
    const member = this.member();
    if (!member) {
      return;
    }
    const load = ++this.lastPreviewLoad;
    this.previewStatus.set('loading');
    try {
      const preview = await this.api.preview(member.id, this.selectedMonths());
      if (load === this.lastPreviewLoad) {
        this.preview.set(preview);
        this.previewStatus.set('ready');
      }
    } catch (error) {
      if (load === this.lastPreviewLoad) {
        this.previewStatus.set('error');
        if (problemCode(error)) {
          this.failure.set(rejectionOf(error, (id) => this.conceptLabel(id)));
        }
      }
    }
  }

  // ---- Conceptos ---------------------------------------------------------------

  protected readonly onToggleMembership = (): void => {
    this.membershipOn.update((on) => !on);
    this.failure.set(null);
  };

  protected groupToggle(option: GroupOption, on: boolean): () => void {
    return () => this.updateGroup(option.enrollmentId, { on });
  }

  /** Elegir un concepto del grupo también lo selecciona. */
  protected chooseConcept(option: GroupOption, conceptId: number): void {
    this.updateGroup(option.enrollmentId, { on: true, conceptId });
  }

  private updateGroup(
    enrollmentId: number,
    change: Partial<{ on: boolean; conceptId: number }>,
  ): void {
    this.groupChoices.update((choices) => ({
      ...choices,
      [enrollmentId]: { ...(choices[enrollmentId] ?? { on: true, conceptId: null }), ...change },
    }));
    this.failure.set(null);
  }

  protected otherToggle(id: number): () => void {
    return () => this.toggleOther(id);
  }

  private toggleOther(id: number): void {
    this.chosenOthers.update((chosen) => {
      const next = new Set(chosen);
      if (!next.delete(id)) {
        next.add(id);
      }
      return next;
    });
    this.failure.set(null);
  }

  private isOtherSelected(concept: ConceptOption): boolean {
    return concept.currentPrice !== 0 && this.chosenOthers().has(concept.id);
  }

  /** Si no se puede emitir en ninguno de los meses elegidos, por qué; si no, `null`. */
  private blockedInEveryMonth(enrollmentId: number | null): string | null {
    const periods = this.preview()?.periods ?? [];
    const reasons = periods.map(
      (period) => period.unavailable.find((u) => u.enrollmentId === enrollmentId)?.reason,
    );
    if (reasons.length === 0 || reasons.some((reason) => reason === undefined)) {
      return null;
    }
    const plural = reasons.length > 1;
    if (new Set(reasons).size > 1) {
      return 'No se puede emitir en los meses elegidos';
    }
    switch (reasons[0]!) {
      case 'ALREADY_ISSUED':
        return 'Ya emitido';
      case 'NOT_BILLED_MONTH':
        return plural ? 'No se cobra en los meses elegidos' : 'No se cobra en el mes elegido';
      case 'OUTSIDE_ENROLLMENT':
        return plural
          ? 'No estaba inscripto en los meses elegidos'
          : 'No estaba inscripto en el mes elegido';
    }
  }

  private sum(cells: Cell[]): number {
    return cells.reduce((sum, cell) => sum + (cell.reason === null ? (cell.amount ?? 0) : 0), 0);
  }

  private conceptLabel(id: number): string {
    const column = this.columns().find((c) => c.concept.id === id);
    if (!column) {
      return 'Uno de los conceptos';
    }
    return column.enrollmentId === undefined
      ? column.title
      : `${column.title} · ${column.subtitle}`;
  }

  // ---- Confirmar ---------------------------------------------------------------

  protected editDueDate(text: string): void {
    this.editedDueDate.set(text);
  }

  /** Manda lo seleccionado; lo que no corresponde en algún mes lo omite el servidor. */
  protected async confirm(): Promise<void> {
    const member = this.member();
    if (!member || !this.canConfirm()) {
      return;
    }
    const dueDate = parseDate(this.dueDate());
    const columns = this.columns();
    this.failure.set(null);
    this.saving.set(true);
    try {
      const charges = await this.api.issue(member.id, {
        periods: this.selectedMonths().map((key) => {
          const [year, month] = key.split('-').map(Number);
          return { year, month };
        }),
        membership: columns.some((column) => column.enrollmentId === null),
        groups: columns.flatMap(({ enrollmentId, concept }) =>
          typeof enrollmentId === 'number' ? [{ enrollmentId, conceptId: concept.id }] : [],
        ),
        otherConceptIds: columns
          .filter((column) => column.enrollmentId === undefined)
          .map((column) => column.concept.id),
        dueDate: dueDate === 'invalid' ? null : dueDate,
      });
      this.issued.set(charges);
    } catch (error) {
      this.failure.set(rejectionOf(error, (id) => this.conceptLabel(id)));
      if (problemCode(error)) {
        // Algo cambió desde que se armó la previa.
        void this.loadPreview();
      }
    } finally {
      this.saving.set(false);
    }
  }

  /** Desde la ficha sigue con el mismo socio; si no, se elige otro. */
  protected startOver(): void {
    this.issued.set(null);
    if (this.fromProfile()) {
      this.clearSelection();
      void this.loadPreview();
    } else {
      this.changeMember();
    }
  }

  protected cancel(): void {
    const member = this.member();
    void this.router.navigate(this.fromProfile() && member ? ['/socios', member.id] : ['/cargos']);
  }
}
