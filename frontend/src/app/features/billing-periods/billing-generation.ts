import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  LucideArrowRight,
  LucideCalendarCheck,
  LucideCalendarClock,
  LucideCalendarPlus,
  LucideChevronRight,
  LucideCircleCheck,
  LucideCircleX,
  LucideIdCard,
  LucideInfo,
  LucideLoaderCircle,
  LucidePencil,
  LucideTags,
  LucideUserRound,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { AuthService } from '../../core/auth/auth.service';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { formatDateTime, monthName, todayIso } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { formatMemberNumber } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import {
  BillableConcept,
  BillableConceptsService,
} from '../billable-concepts/billable-concepts.service';
import { FORBIDDEN } from '../charges/charge-issue-messages';
import { DisciplinesService } from '../disciplines/disciplines.service';
import {
  BillingGenerationService,
  BillingPreview,
  GenerationResult,
  PreviewConcept,
} from './billing-generation.service';

/** Un bloque del detalle: la cuota societaria o las actividades de una disciplina. */
interface ConceptSection {
  key: string;
  title: string;
  icon: { key: string; color: string } | null;
  total: number;
  concepts: PreviewConcept[];
}

@Component({
  selector: 'app-billing-generation',
  imports: [
    RouterLink,
    Modal,
    DisciplineIcon,
    LucideArrowRight,
    LucideCalendarCheck,
    LucideCalendarClock,
    LucideCalendarPlus,
    LucideChevronRight,
    LucideCircleCheck,
    LucideCircleX,
    LucideIdCard,
    LucideInfo,
    LucideLoaderCircle,
    LucidePencil,
    LucideTags,
    LucideUserRound,
  ],
  host: { class: 'flex flex-col gap-6' },
  templateUrl: './billing-generation.html',
})
export class BillingGeneration {
  private readonly api = inject(BillingGenerationService);
  private readonly conceptsApi = inject(BillableConceptsService);
  private readonly disciplinesApi = inject(DisciplinesService);
  private readonly auth = inject(AuthService);
  protected readonly generationIcon = LucideCalendarPlus;
  protected readonly formatMoney = formatMoney;
  protected readonly formatMemberNumber = formatMemberNumber;
  protected readonly options = availableMonths();
  protected readonly selection = signal(0);
  protected readonly selected = computed(() => this.options[this.selection()]);
  protected readonly loadState = signal<'loading' | 'ready' | 'not-found' | 'error'>('loading');
  protected readonly preview = signal<BillingPreview | null>(null);
  protected readonly period = computed(() => this.preview()?.period ?? null);
  protected readonly confirmation = signal(false);
  protected readonly checking = signal(false);
  protected readonly generating = signal(false);
  protected readonly result = signal<GenerationResult | null>(null);
  /** Lo que se mostró al pedir la confirmación: se vuelve a calcular en ese momento. */
  protected readonly toIssue = signal({ count: 0, total: 0 });
  /** Por qué no se pudo cargar la previa o terminar la generación. */
  protected readonly error = signal<string | null>(null);
  private readonly catalog = signal<BillableConcept[]>([]);
  private readonly disciplines = signal<ReadonlyMap<number, { key: string; color: string }>>(
    new Map(),
  );
  private request = 0;

  protected readonly canGenerate = computed(() =>
    this.auth.user()?.roles.some((role) => role === 'ADMIN' || role === 'STAFF'),
  );
  protected readonly hasMissing = computed(() => {
    const preview = this.preview();
    return (
      !!preview &&
      (preview.missingPrice.length > 0 ||
        preview.missingAccount.length > 0 ||
        preview.pendingReclassification.length > 0 ||
        preview.minorsWithoutGuardian.length > 0)
    );
  });
  protected readonly generatedOn = computed(() => {
    const instant = this.period()?.generatedAt;
    if (!instant) return null;
    const [date, time] = formatDateTime(instant).split(' ');
    return `${date} a las ${time}`;
  });
  /** De la cuota societaria de una categoría se corrige la cuenta en la categoría. */
  protected readonly accountCategories = computed(
    () =>
      new Map(
        this.catalog().flatMap(({ id, chargeType, category }) =>
          chargeType === 'MEMBERSHIP' && category ? [[id, category.id] as const] : [],
        ),
      ),
  );
  /** La cuota societaria y después las actividades agrupadas por disciplina, en el orden que llegan. */
  protected readonly sections = computed<ConceptSection[]>(() => {
    const preview = this.preview();
    if (!preview) return [];
    const byId = new Map(this.catalog().map((concept) => [concept.id, concept]));
    const sections = new Map<string, ConceptSection>();
    for (const concept of preview.concepts) {
      const discipline = byId.get(concept.conceptId)?.group?.discipline;
      const key =
        concept.chargeType === 'MEMBERSHIP'
          ? 'membership'
          : discipline
            ? `discipline-${discipline.id}`
            : 'activity';
      let section = sections.get(key);
      if (!section) {
        section = {
          key,
          title:
            key === 'membership'
              ? 'Cuota societaria'
              : discipline
                ? `Actividades · ${discipline.name}`
                : 'Actividades',
          icon: discipline ? (this.disciplines().get(discipline.id) ?? null) : null,
          total: 0,
          concepts: [],
        };
        sections.set(key, section);
      }
      section.concepts.push(concept);
      section.total += concept.total;
    }
    return [...sections.values()];
  });

  constructor() {
    void this.loadCatalog();
    void this.load();
  }

  protected select(index: number): void {
    if (this.selection() === index) return;
    this.selection.set(index);
    this.result.set(null);
    void this.load();
  }

  protected async load(): Promise<void> {
    const request = ++this.request;
    const { year, month } = this.selected();
    this.loadState.set('loading');
    this.error.set(null);
    try {
      const preview = await this.api.preview(year, month);
      if (request !== this.request) return;
      this.preview.set(preview);
      this.loadState.set('ready');
    } catch (error) {
      if (request !== this.request) return;
      this.preview.set(null);
      const problem = asProblem(error);
      if (problem?.code === 'PERIOD_NOT_FOUND') {
        this.loadState.set('not-found');
        return;
      }
      this.error.set(
        problem?.code === 'FORBIDDEN'
          ? FORBIDDEN
          : problem?.code === 'PERIOD_OUT_OF_RANGE' || problem?.code === 'UNAUTHENTICATED'
            ? problem.title
            : null,
      );
      this.loadState.set('error');
    }
  }

  /** Vuelve a pedir la previa: si sigue lista, pide confirmar con los números de ese momento. */
  protected async askConfirmation(): Promise<void> {
    if (this.checking() || !this.preview()?.readyToGenerate) return;
    this.checking.set(true);
    this.result.set(null);
    this.error.set(null);
    const request = ++this.request;
    const { year, month } = this.selected();
    try {
      const preview = await this.api.preview(year, month);
      if (request !== this.request) return;
      this.preview.set(preview);
      if (preview.readyToGenerate) {
        this.toIssue.set({
          count: preview.membership.count + preview.activity.count,
          total: preview.membership.total + preview.activity.total,
        });
        this.confirmation.set(true);
      }
    } catch {
      if (request === this.request) {
        this.error.set('No se pudo actualizar la previa. Podés volver a intentar.');
      }
    } finally {
      this.checking.set(false);
    }
  }

  protected closeConfirmation(): void {
    if (!this.generating()) this.confirmation.set(false);
  }

  protected async generate(): Promise<void> {
    const period = this.period();
    if (this.generating() || !this.canGenerate() || period?.status !== 'OPEN') return;

    this.generating.set(true);
    this.result.set(null);
    this.error.set(null);
    let reload = false;
    try {
      const result = await this.api.generate(period.year, period.month);
      this.result.set(result);
      reload = true;
    } catch (error) {
      const problem = asProblem(error);
      switch (problem?.code) {
        // Algo cambió desde la previa: se vuelve a calcular para mostrar cómo quedó.
        case 'MISSING_BILLING_DATA':
        case 'PERIOD_ALREADY_GENERATED':
        case 'PERIOD_NOT_FOUND':
          reload = true;
          break;
        case 'PERIOD_OUT_OF_RANGE':
        case 'UNAUTHENTICATED':
          this.error.set(problem.title);
          break;
        case 'FORBIDDEN':
          this.error.set(FORBIDDEN);
          break;
        case 'INTERNAL_ERROR':
          this.error.set(
            'No quedó ningún cargo emitido y el período sigue sin generar. Podés volver a intentar.',
          );
          break;
        default:
          this.error.set('No se pudo confirmar el resultado. Podés volver a intentar.');
      }
    } finally {
      this.generating.set(false);
      this.confirmation.set(false);
    }
    if (reload) await this.refresh();
  }

  /** Vuelve a calcular la previa sin borrar lo que se está mostrando mientras tanto. */
  private async refresh(): Promise<void> {
    const request = ++this.request;
    const { year, month } = this.selected();
    try {
      const preview = await this.api.preview(year, month);
      if (request === this.request) this.preview.set(preview);
    } catch (error) {
      if (request !== this.request) return;
      if (asProblem(error)?.code === 'PERIOD_NOT_FOUND') {
        this.preview.set(null);
        this.loadState.set('not-found');
      }
    }
  }

  /** Para agrupar las actividades por disciplina y llevar cada faltante a su pantalla. */
  private async loadCatalog(): Promise<void> {
    const [concepts, disciplines] = await Promise.all([
      this.conceptsApi.list().catch(() => []),
      this.disciplinesApi.list().catch(() => []),
    ]);
    this.catalog.set(concepts);
    this.disciplines.set(
      new Map(disciplines.map(({ id, icon, colorHex }) => [id, { key: icon, color: colorHex }])),
    );
  }
}

function availableMonths() {
  const [year, month] = todayIso().split('-').map(Number);
  const next = new Date(Date.UTC(year, month));
  return [
    { year, month, caption: 'Mes en curso', label: `${monthName(month)} ${year}` },
    {
      year: next.getUTCFullYear(),
      month: next.getUTCMonth() + 1,
      caption: 'Mes siguiente',
      label: `${monthName(next.getUTCMonth() + 1)} ${next.getUTCFullYear()}`,
    },
  ];
}
