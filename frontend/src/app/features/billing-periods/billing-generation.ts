import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  LucideArrowRight,
  LucideCalendarDays,
  LucideCalendarPlus,
  LucideChevronRight,
  LucideCircleCheck,
  LucideCircleX,
  LucideInfo,
  LucideLoaderCircle,
  LucidePencil,
  LucideTags,
  LucideUserRound,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { AuthService } from '../../core/auth/auth.service';
import { formatDateTime, monthName, todayIso } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { formatMemberNumber } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import { BillableConceptsService } from '../billable-concepts/billable-concepts.service';
import { FORBIDDEN } from '../charges/charge-issue-messages';
import { BillingPeriod, ChargeIssueService } from '../charges/charge-issue.service';
import {
  BillingGenerationService,
  GenerationResult,
  MissingBillingData,
} from './billing-generation.service';

@Component({
  selector: 'app-billing-generation',
  imports: [
    RouterLink,
    Modal,
    LucideArrowRight,
    LucideCalendarDays,
    LucideCalendarPlus,
    LucideChevronRight,
    LucideCircleCheck,
    LucideCircleX,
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
  private readonly periodsApi = inject(ChargeIssueService);
  private readonly auth = inject(AuthService);
  protected readonly generationIcon = LucideCalendarPlus;
  protected readonly formatMoney = formatMoney;
  protected readonly formatMemberNumber = formatMemberNumber;
  protected readonly options = availableMonths();
  protected readonly selection = signal(0);
  protected readonly selected = computed(() => this.options[this.selection()]);
  private readonly periods = signal<BillingPeriod[]>([]);
  protected readonly period = computed(() => {
    const { year, month } = this.selected();
    return this.periods().find((period) => period.year === year && period.month === month);
  });
  protected readonly loadState = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly confirmation = signal(false);
  protected readonly generating = signal(false);
  protected readonly result = signal<GenerationResult | null>(null);
  protected readonly missing = signal<MissingBillingData | null>(null);
  protected readonly accountCategories = signal<ReadonlyMap<number, number>>(new Map());
  protected readonly error = signal<string | null>(null);
  protected readonly canGenerate = computed(() =>
    this.auth.user()?.roles.some((role) => role === 'ADMIN' || role === 'STAFF'),
  );
  protected readonly generatedOn = computed(() => {
    const instant = this.period()?.generatedAt;
    if (!instant) return null;
    const [date, time] = formatDateTime(instant).split(' ');
    return `${date} a las ${time}`;
  });
  protected readonly missingPeriodMessage = computed(() => {
    const { year, label } = this.selected();
    return this.periods().some((period) => period.year === year)
      ? `El período de ${label.toLowerCase()} todavía no fue creado.`
      : `El año ${year} todavía no tiene períodos creados.`;
  });

  constructor() {
    void this.load();
  }

  protected async load(): Promise<void> {
    this.loadState.set('loading');
    try {
      const years = new Set(this.options.map(({ year }) => year));
      const periods = await Promise.all([...years].map((year) => this.periodsApi.periods(year)));
      this.periods.set(periods.flat());
      this.loadState.set('ready');
    } catch (error) {
      this.error.set(asProblem(error)?.code === 'FORBIDDEN' ? FORBIDDEN : null);
      this.loadState.set('error');
    }
  }

  protected select(index: number): void {
    this.selection.set(index);
    if (this.loadState() !== 'error') this.error.set(null);
    this.missing.set(null);
    this.result.set(null);
  }

  protected closeConfirmation(): void {
    if (!this.generating()) this.confirmation.set(false);
  }

  protected async generate(): Promise<void> {
    const period = this.period();
    if (this.generating() || !this.canGenerate() || period?.status !== 'OPEN') return;

    this.generating.set(true);
    this.result.set(null);
    this.missing.set(null);
    this.error.set(null);
    try {
      const result = await this.api.generate(period.year, period.month);
      this.replacePeriod(result.period);
      this.result.set(result);
    } catch (error) {
      const problem = asProblem(error);
      switch (problem?.code) {
        case 'MISSING_BILLING_DATA': {
          const missing = problem.details as unknown as MissingBillingData;
          if (missing.missingAccount.length) {
            const concepts = await this.conceptsApi.list().catch(() => []);
            this.accountCategories.set(
              new Map(
                concepts.flatMap(({ id, chargeType, category }) =>
                  chargeType === 'MEMBERSHIP' && category ? [[id, category.id] as const] : [],
                ),
              ),
            );
          }
          this.missing.set(missing);
          break;
        }
        case 'PERIOD_ALREADY_GENERATED': {
          const generatedAt = problem.details?.['generatedAt'];
          this.replacePeriod({
            ...period,
            status: 'GENERATED',
            generatedAt: typeof generatedAt === 'string' ? generatedAt : null,
          });
          break;
        }
        case 'PERIOD_NOT_FOUND':
          this.periods.update((periods) => periods.filter((item) => item.id !== period.id));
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
  }

  private replacePeriod(period: BillingPeriod): void {
    this.periods.update((periods) =>
      periods.map((item) => (item.id === period.id ? period : item)),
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
