import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  LucideChevronDown,
  LucideChevronRight,
  LucideCircleCheck,
  LucideDynamicIcon,
  LucideFunnelX,
  LucideHandCoins,
  LucidePhone,
  LucidePlus,
  LucidePower,
  LucideReceipt,
  LucideRotateCcw,
  LucideSearch,
  LucideSearchX,
  LucideShieldX,
  LucideUserCheck,
  LucideUsersRound,
} from '@lucide/angular';
import { problemCode } from '../../core/api/api-problem';
import { formatDate, monthName, todayIso } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { formatMemberNumber } from '../../shared/format/person';
import {
  CollectionFollowUpService,
  CollectorSummary,
  FollowUp,
  Visit,
  VisitResult,
  Visits,
} from './collection-follow-up.service';
import { ResultFilter } from './result-filter';
import { VisitReceiptDialog } from './visit-receipt-dialog';
import { CALL_BACK, VISIT_RESULTS, VISIT_RESULT_ORDER } from './visit-results';

type Mode = 'collector' | 'all';
type Status = 'loading' | 'ready' | 'error' | 'forbidden';

/** Una cifra del resumen de la cartera. */
interface SummaryFigure {
  label: string;
  value: string;
  /** Círculo de ícono: verde lo cobrado, ámbar lo sin rendir. */
  tone?: 'success' | 'warning';
}

/** Años que se ofrecen: cinco para atrás y el que viene (la cartera se arma por adelantado). */
const YEARS_BACK = 5;

/**
 * Seguimiento de cobradores (US-83): cómo le fue a cada cobrador con su cartera en
 * un mes, visita por visita, y cuánto tiene sin rendir. «Por cobrador» muestra el
 * resumen y las visitas de uno; «Comparar todos», los resúmenes de todos los que
 * tuvieron cartera. Buscar un socio trae sus visitas del mes de cualquier cobrador.
 * Solo consulta.
 */
@Component({
  selector: 'app-collection-follow-up',
  imports: [
    LucideChevronDown,
    LucideChevronRight,
    LucideCircleCheck,
    LucideDynamicIcon,
    LucideFunnelX,
    LucideHandCoins,
    LucidePhone,
    LucidePlus,
    LucidePower,
    LucideReceipt,
    LucideRotateCcw,
    LucideSearch,
    LucideSearchX,
    LucideShieldX,
    LucideUserCheck,
    LucideUsersRound,
    ResultFilter,
    RouterLink,
    VisitReceiptDialog,
  ],
  templateUrl: './collection-follow-up.html',
  host: { class: 'flex flex-1 flex-col gap-6 short:gap-4' },
})
export class CollectionFollowUp {
  private readonly api = inject(CollectionFollowUpService);

  protected readonly results = VISIT_RESULTS;
  protected readonly formatMoney = formatMoney;
  protected readonly formatDate = formatDate;
  protected readonly formatMemberNumber = formatMemberNumber;

  // ---- Filtros -----------------------------------------------------------

  protected readonly mode = signal<Mode>('collector');
  /** `AAAA-MM`; arranca en el mes en curso. */
  protected readonly month = signal(todayIso().slice(0, 7));
  protected readonly collectorId = signal<number | null>(null);
  protected readonly selectedResults = signal<readonly VisitResult[]>([]);
  protected readonly search = signal('');

  protected readonly monthOptions = Array.from({ length: 12 }, (_, i) => ({
    value: i + 1,
    label: monthName(i + 1),
  }));
  protected readonly yearOptions = (() => {
    const year = Number(todayIso().slice(0, 4));
    return Array.from({ length: YEARS_BACK + 2 }, (_, i) => year + 1 - i);
  })();
  protected readonly year = computed(() => Number(this.month().slice(0, 4)));
  protected readonly monthNumber = computed(() => Number(this.month().slice(5, 7)));
  protected readonly monthTitle = computed(() => `${monthName(this.monthNumber())} ${this.year()}`);

  /** Con algo escrito, se buscan las visitas del socio de cualquier cobrador. */
  protected readonly searching = computed(() => this.search().trim() !== '');
  protected readonly hasFilters = computed(
    () => this.selectedResults().length > 0 || this.searching(),
  );
  protected readonly callingBack = computed(() => {
    const selected = this.selectedResults();
    return selected.length === CALL_BACK.length && CALL_BACK.every((r) => selected.includes(r));
  });

  // ---- Resúmenes ---------------------------------------------------------

  protected readonly status = signal<Status>('loading');
  protected readonly followUp = signal<FollowUp | null>(null);
  protected readonly collectors = computed(() => this.followUp()?.collectors ?? []);
  protected readonly summary = computed(
    () => this.collectors().find((c) => c.collector.id === this.collectorId()) ?? null,
  );

  /** Las cifras de la cartera, en el orden del diseño. */
  protected readonly figures = computed<SummaryFigure[]>(() => {
    const s = this.summary();
    if (!s) {
      return [];
    }
    return [
      { label: 'Socios', value: String(s.assigned) },
      {
        label: 'Cobrados',
        value: `${s.collected} · ${formatMoney(s.collectedAmount)}`,
        tone: 'success',
      },
      { label: 'Ya habían pagado', value: String(s.alreadyPaid) },
      { label: 'Van a pagar después', value: String(s.willPayLater) },
      { label: 'No estaban', value: String(s.notHome) },
      { label: 'No quisieron pagar', value: String(s.refused) },
      { label: 'Se mudaron', value: String(s.moved) },
      { label: 'Pendientes', value: String(s.pending) },
      { label: 'Sin rendir', value: formatMoney(s.unrendered), tone: 'warning' },
    ];
  });

  // ---- Visitas -----------------------------------------------------------

  protected readonly visitsStatus = signal<Status>('loading');
  protected readonly visits = signal<Visits | null>(null);
  /** El recibo que se está viendo. */
  protected readonly receipt = signal<Visit | null>(null);

  /** Solo vale la respuesta del último pedido de cada tipo. */
  private lastSummaries = 0;
  private lastVisits = 0;

  constructor() {
    void this.loadSummaries();
  }

  /** Los resúmenes del mes; después, las visitas del cobrador elegido (o de la búsqueda). */
  protected async loadSummaries(): Promise<void> {
    const month = this.month();
    const id = ++this.lastSummaries;
    this.status.set('loading');
    try {
      const followUp = await this.api.summaries(month);
      if (id !== this.lastSummaries) {
        return;
      }
      this.followUp.set(followUp);
      const ids = followUp.collectors.map((c) => c.collector.id);
      if (!ids.includes(this.collectorId() ?? -1)) {
        this.collectorId.set(ids[0] ?? null);
      }
      this.status.set('ready');
      void this.loadVisits();
    } catch (error) {
      if (id === this.lastSummaries) {
        this.status.set(problemCode(error) === 'FORBIDDEN' ? 'forbidden' : 'error');
      }
    }
  }

  protected async loadVisits(): Promise<void> {
    if (this.mode() !== 'collector') {
      return;
    }
    const searching = this.searching();
    const collectorId = searching ? null : this.collectorId();
    if (!searching && collectorId === null) {
      this.visits.set(null);
      return;
    }
    const id = ++this.lastVisits;
    this.visitsStatus.set('loading');
    try {
      const visits = await this.api.visits({
        month: this.month(),
        collectorId,
        results: this.selectedResults(),
        search: this.search(),
      });
      if (id !== this.lastVisits) {
        return;
      }
      this.visits.set(visits);
      this.visitsStatus.set('ready');
    } catch (error) {
      if (id === this.lastVisits) {
        this.visitsStatus.set(problemCode(error) === 'FORBIDDEN' ? 'forbidden' : 'error');
      }
    }
  }

  protected onMonth(value: string): void {
    this.setMonth(this.year(), Number(value));
  }

  protected onYear(value: string): void {
    this.setMonth(Number(value), this.monthNumber());
  }

  private setMonth(year: number, month: number): void {
    this.month.set(`${year}-${String(month).padStart(2, '0')}`);
    void this.loadSummaries();
  }

  protected onCollector(value: string): void {
    this.collectorId.set(Number(value));
    void this.loadVisits();
  }

  protected setMode(mode: Mode): void {
    if (mode === this.mode()) {
      return;
    }
    this.mode.set(mode);
    void this.loadVisits();
  }

  /** Desde la comparación, ver la cartera de ese cobrador. */
  protected openCollector(summary: CollectorSummary): void {
    this.collectorId.set(summary.collector.id);
    this.search.set('');
    this.mode.set('collector');
    void this.loadVisits();
  }

  protected toggleResult(result: VisitResult): void {
    const selected = this.selectedResults();
    const next = selected.includes(result)
      ? selected.filter((r) => r !== result)
      : VISIT_RESULT_ORDER.filter((r) => r === result || selected.includes(r));
    this.selectedResults.set(next);
    void this.loadVisits();
  }

  /** «A quién volver»: los que van a pagar después y los que no estaban. */
  protected toggleCallBack(): void {
    this.selectedResults.set(this.callingBack() ? [] : [...CALL_BACK]);
    void this.loadVisits();
  }

  protected onSearch(value: string): void {
    this.search.set(value);
    void this.loadVisits();
  }

  protected clearFilters(): void {
    this.selectedResults.set([]);
    this.search.set('');
    void this.loadVisits();
  }

  protected openReceipt(visit: Visit, event: Event): void {
    event.stopPropagation();
    this.receipt.set(visit);
  }

  /** La deuda de hoy; sin deuda se indica aparte. */
  protected hasDebt(visit: Visit): boolean {
    return visit.debt > 0;
  }
}
