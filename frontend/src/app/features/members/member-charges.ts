import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import {
  LucideArrowDown,
  LucideBan,
  LucideBanknote,
  LucideChevronLeft,
  LucideChevronRight,
  LucideCircleCheck,
  LucideCircleX,
  LucideClock,
  LucideDynamicIcon,
  LucideFilePlus,
  LucideHistory,
  LucideHourglass,
  LucideLoaderCircle,
  LucideReceipt,
  LucideRepeat,
  LucideRotateCcw,
  LucideUserRound,
} from '@lucide/angular';
import { formatDate, todayIso } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { formatPerson } from '../../shared/format/person';
import { CancellingCharge, ChargeCancelDialog } from '../charges/charge-cancel-dialog';
import { chargeConcept } from '../payments/charge-label';
import { ChargeActionDialog, ChargeSummary } from './charge-action-dialog';
import {
  ChargeHistoryPage,
  ChargePeriod,
  HistoryCharge,
  HistoryDirection,
  MemberChargesService,
  PendingCharge,
  PendingCharges,
} from './member-charges.service';
import { MemberAccountStatus, MemberProfile } from './members.service';

type LoadStatus = 'loading' | 'ready' | 'error';
type PageLink = number | 'gap';

export const MEMBER_ACCOUNT_STYLES = {
  UP_TO_DATE: {
    label: 'Al día',
    icon: LucideCircleCheck,
    text: 'text-success',
    panel: 'border-success-border bg-success-bg text-success',
    badge: 'border-success-border',
  },
  GRACE: {
    label: 'En tolerancia',
    icon: LucideClock,
    text: 'text-warning',
    panel: 'border-warning-border bg-warning-bg text-warning',
    badge: 'border-warning-border',
  },
  DELINQUENT: {
    label: 'Moroso',
    icon: LucideCircleX,
    text: 'text-danger',
    panel: 'border-danger-border bg-danger-bg text-danger',
    badge: 'border-danger-border',
  },
} satisfies Record<MemberAccountStatus['status'], object>;

export function daysLabel(days: number): string {
  return days === 1 ? '1 día' : `${days} días`;
}

/** `{ year: 2026, month: 9 }` → `09/2026`. */
export function formatPeriod(period: ChargePeriod): string {
  return `${String(period.month).padStart(2, '0')}/${period.year}`;
}

/**
 * Solapa Cuotas y pagos de la ficha del socio (US-47): todos sus cargos
 * pendientes, sin paginar y con el total adeudado, y a pedido el histórico de
 * pagados y anulados, de a 5. Los pendientes no dependen de la página del
 * histórico: siempre quedan a la vista. Un pendiente se anula desde su menú
 * (US-46), salvo que esté en el débito del mes. Emitirle cargos (US-48) y ver
 * el recibo de un pago (US-53) se abren desde acá.
 */
@Component({
  selector: 'app-member-charges',
  imports: [
    ChargeActionDialog,
    ChargeCancelDialog,
    LucideArrowDown,
    LucideBan,
    LucideBanknote,
    LucideChevronLeft,
    LucideChevronRight,
    LucideCircleCheck,
    LucideDynamicIcon,
    LucideFilePlus,
    LucideHistory,
    LucideHourglass,
    LucideLoaderCircle,
    LucideReceipt,
    LucideRepeat,
    LucideRotateCcw,
    LucideUserRound,
  ],
  host: {
    class: 'flex flex-none flex-col gap-6',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'closeMenu()',
  },
  template: `
    @let focusRing =
      'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900';
    @let secondaryButton =
      'inline-flex h-10 cursor-pointer items-center gap-2 rounded-md border border-neutral-300 bg-white px-4 text-sm font-semibold hover:border-neutral-900 hover:bg-neutral-100 ' +
      focusRing;
    @let pageButton =
      'inline-flex h-8 min-w-8 items-center gap-1.5 rounded-md border border-neutral-300 bg-white px-3 text-sm font-semibold enabled:cursor-pointer enabled:hover:bg-neutral-100 disabled:cursor-not-allowed disabled:opacity-50 ' +
      focusRing;

    @if (accountSummary(); as summary) {
      <section
        aria-label="Situación de cuenta"
        class="flex flex-col gap-1.5 rounded-lg border px-6 py-4 tabular-nums"
        [class]="summary.style.panel"
      >
        <div class="flex flex-wrap items-center gap-3">
          <span class="inline-flex items-center gap-1 rounded-md border px-2 py-0.5 text-xs font-semibold"
                [class]="summary.style.badge">
            <svg [lucideIcon]="summary.style.icon" [size]="14" aria-hidden="true"></svg>
            {{ summary.style.label }}
          </span>
          <span class="text-xl font-semibold">
            {{ summary.noPending ? 'Sin cargos pendientes' : summary.days + ' de atraso' }}
          </span>
        </div>
        <p class="text-sm text-pretty">
          @if (pendingItems().length) {
            Debe {{ formatMoney(totalDue()) }} ·
          }
          @if (summary.oldestDueDate; as dueDate) {
            cargo pendiente más viejo vencido el {{ formatDate(dueDate) }} · tolerancia vigente:
            {{ summary.grace }}
          } @else if (summary.nextDueDate; as nextDate) {
            @if (summary.dueToday) {
              el cargo pendiente más viejo vence hoy, {{ formatDate(nextDate) }}
            } @else {
              ningún cargo pendiente venció todavía · próximo vencimiento: {{ formatDate(nextDate) }}
            }
          } @else {
            No figura atraso ni mora.
          }
        </p>
      </section>
    } @else if (account() === 'error') {
      <div class="flex flex-wrap items-center gap-3 text-sm" role="alert">
        No pudimos cargar la situación de cuenta.
        <button type="button" [class]="secondaryButton" (click)="refreshAccount.emit()">
          Reintentar
        </button>
      </div>
    } @else {
      <p role="status" class="text-sm text-neutral-500">Cargando la situación de cuenta…</p>
    }

    <!-- A quién se le reclaman los cargos de un menor -->
    @if (billedTo(); as billedTo) {
      <p data-testid="billed-to" class="flex items-center gap-2 text-sm text-neutral-700">
        <svg
          lucideUserRound
          [size]="16"
          aria-hidden="true"
          class="flex-none text-neutral-600"
        ></svg>
        <span>
          Cargos a nombre de
          <span class="font-semibold text-neutral-900">{{ formatPerson(billedTo) }}</span>
          · {{ billedToRole() }}
        </span>
      </p>
    }

    <!-- Pendientes -->
    <section aria-labelledby="charges-pending-title" class="flex flex-col gap-3">
      <div class="flex min-h-10 items-center justify-between gap-4">
        <h2 id="charges-pending-title" class="subsection-title flex items-center gap-2">
          <svg lucideHourglass [size]="16" aria-hidden="true"></svg>
          Cargos pendientes
        </h2>
        <div class="flex items-center gap-6">
          <label class="flex cursor-pointer items-center gap-3 text-sm whitespace-nowrap">
            Ver histórico (pagados y anulados)
            <button
              type="button"
              role="switch"
              [attr.aria-checked]="showHistory()"
              aria-label="Ver histórico (pagados y anulados)"
              [class]="
                'relative h-5 w-9 flex-none cursor-pointer rounded-full ' +
                focusRing +
                (showHistory() ? ' bg-neutral-900' : ' bg-neutral-300')
              "
              (click)="toggleHistory()"
            >
              <span
                class="absolute top-0.5 size-4 rounded-full bg-white transition-[left] duration-100"
                [class]="showHistory() ? 'left-[18px]' : 'left-0.5'"
              ></span>
            </button>
          </label>
          @if (member().status === 'ACTIVE') {
            <button
              type="button"
              [class]="
                'inline-flex h-10 flex-none cursor-pointer items-center justify-center gap-2 rounded-md bg-neutral-900 px-4 text-sm font-semibold whitespace-nowrap text-white hover:bg-neutral-700 ' +
                focusRing
              "
              (click)="issue.emit()"
            >
              <svg lucideFilePlus [size]="16" aria-hidden="true"></svg>
              Emitir cargos
            </button>
          }
        </div>
      </div>

      @switch (pendingStatus()) {
        @case ('loading') {
          <div
            role="status"
            class="flex items-center justify-center gap-2 py-12 text-sm text-neutral-500"
          >
            <svg lucideLoaderCircle [size]="16" aria-hidden="true" class="animate-spin"></svg>
            Cargando los cargos pendientes…
          </div>
        }
        @case ('error') {
          <div role="alert" class="flex flex-col items-center gap-3 py-12 text-center">
            <p class="text-sm text-neutral-500">No pudimos cargar los cargos pendientes.</p>
            <button type="button" [class]="secondaryButton" (click)="loadPending()">
              <svg lucideRotateCcw [size]="16" aria-hidden="true"></svg>
              Reintentar
            </button>
          </div>
        }
        @case ('ready') {
          @if (pendingItems().length === 0) {
            <div
              data-testid="up-to-date"
              class="flex flex-col items-center justify-center gap-2 rounded-lg border bg-white px-6 py-12 text-center"
            >
              <span
                class="mb-1 flex size-9 items-center justify-center rounded-full bg-success-bg text-success"
              >
                <svg lucideCircleCheck [size]="16" aria-hidden="true"></svg>
              </span>
              <div class="text-base font-semibold">Está al día</div>
              <p class="text-sm text-neutral-500">No tiene cargos pendientes.</p>
            </div>
          } @else {
            <div class="rounded-lg border bg-white">
              <table class="w-full table-fixed" aria-label="Cargos pendientes">
                <thead class="border-b bg-neutral-100">
                  <tr class="h-10">
                    <th scope="col" class="table-header w-28 rounded-tl-lg px-3 text-left">
                      Período
                    </th>
                    <th scope="col" class="table-header px-3 text-left">Concepto</th>
                    <th scope="col" class="table-header w-44 px-3 text-right">Vencimiento</th>
                    <th scope="col" class="table-header w-40 px-3 text-right">Importe</th>
                    <th scope="col" class="w-14 rounded-tr-lg px-3">
                      <span class="sr-only">Acciones</span>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  @for (charge of pendingItems(); track charge.id) {
                    @let menuOpen = openMenuId() === charge.id;
                    <tr class="h-11 border-b border-neutral-100 hover:bg-neutral-100">
                      <td class="px-3 text-sm">{{ formatPeriod(charge.period) }}</td>
                      <td class="px-3 py-2 text-sm font-semibold wrap-anywhere">
                        {{ charge.description }}
                      </td>
                      <td class="px-3 py-2 text-right text-sm">
                        {{ formatDate(charge.dueDate) }}
                        @if (charge.inDebit) {
                          <span
                            title="Se cobra por débito automático este mes: no se puede anular"
                            class="mt-0.5 inline-flex items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold whitespace-nowrap text-neutral-600"
                          >
                            <svg lucideRepeat [size]="14" aria-hidden="true"></svg>
                            En débito del mes
                          </span>
                        }
                      </td>
                      <td class="px-3 text-right text-sm font-semibold">
                        {{ formatMoney(charge.amount) }}
                      </td>
                      <td class="px-3">
                        @if (!charge.inDebit) {
                          <div class="relative flex justify-end" data-row-menu>
                            <button
                              type="button"
                              aria-haspopup="menu"
                              [attr.aria-expanded]="menuOpen"
                              [attr.aria-label]="'Acciones de ' + charge.description"
                              [class]="
                                'flex size-7 cursor-pointer items-center justify-center rounded-md border text-sm font-semibold hover:border-neutral-200 hover:bg-neutral-100 hover:text-neutral-900 ' +
                                focusRing +
                                (menuOpen
                                  ? ' border-neutral-200 bg-neutral-100 text-neutral-900'
                                  : ' border-transparent text-neutral-500')
                              "
                              (click)="toggleMenu(charge.id, $event)"
                            >
                              ···
                            </button>
                            @if (menuOpen) {
                              <div
                                role="menu"
                                [attr.aria-label]="'Acciones de ' + charge.description"
                                class="absolute top-[calc(100%+4px)] right-0 z-50 flex w-max min-w-[200px] flex-col rounded-lg border bg-white p-1 text-left"
                              >
                                <button
                                  type="button"
                                  role="menuitem"
                                  class="flex w-full cursor-pointer items-center gap-2 rounded-md px-3 py-2 text-left text-sm whitespace-nowrap text-danger hover:bg-danger-bg focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900"
                                  (click)="cancelCharge(charge)"
                                >
                                  <svg
                                    lucideBan
                                    [size]="16"
                                    aria-hidden="true"
                                    class="flex-none"
                                  ></svg>
                                  Anular cargo
                                </button>
                              </div>
                            }
                          </div>
                        }
                      </td>
                    </tr>
                  }
                </tbody>
                <tfoot>
                  <tr class="h-11 bg-neutral-100">
                    <td class="rounded-bl-lg" colspan="2"></td>
                    <th
                      scope="row"
                      class="px-3 text-right text-sm font-semibold whitespace-nowrap text-neutral-900"
                    >
                      <span class="inline-flex items-center gap-2">
                        <svg lucideBanknote [size]="16" aria-hidden="true"></svg>
                        Total adeudado
                      </span>
                    </th>
                    <td
                      data-testid="total-due"
                      class="px-3 text-right text-sm font-semibold text-danger"
                    >
                      {{ formatMoney(totalDue()) }}
                    </td>
                    <td class="rounded-br-lg"></td>
                  </tr>
                </tfoot>
              </table>
            </div>
          }
        }
      }
    </section>

    <!-- Histórico -->
    @if (showHistory()) {
      <section aria-labelledby="charges-history-title" class="flex flex-col gap-3">
        <h2 id="charges-history-title" class="subsection-title flex items-center gap-2">
          <svg lucideHistory [size]="16" aria-hidden="true"></svg>
          Histórico
        </h2>

        @switch (historyStatus()) {
          @case ('loading') {
            <div
              role="status"
              class="flex items-center justify-center gap-2 py-12 text-sm text-neutral-500"
            >
              <svg lucideLoaderCircle [size]="16" aria-hidden="true" class="animate-spin"></svg>
              Cargando el histórico…
            </div>
          }
          @case ('error') {
            <div role="alert" class="flex flex-col items-center gap-3 py-12 text-center">
              <p class="text-sm text-neutral-500">No pudimos cargar el histórico de cargos.</p>
              <button type="button" [class]="secondaryButton" (click)="loadHistory()">
                <svg lucideRotateCcw [size]="16" aria-hidden="true"></svg>
                Reintentar
              </button>
            </div>
          }
          @case ('ready') {
            @if (historyTotal() === 0) {
              <div
                data-testid="no-history"
                class="flex flex-col items-center justify-center gap-2 rounded-lg border bg-white px-6 py-12 text-center"
              >
                <span
                  class="mb-1 flex size-9 items-center justify-center rounded-full bg-neutral-100 text-neutral-600"
                >
                  <svg lucideHistory [size]="16" aria-hidden="true"></svg>
                </span>
                <div class="text-base font-semibold">Sin cargos pagados ni anulados</div>
                <p class="text-sm text-neutral-500">
                  Cuando pague o se anule un cargo, va a aparecer acá.
                </p>
              </div>
            } @else {
              <div class="overflow-hidden rounded-lg border bg-white">
                <table class="w-full table-fixed" aria-label="Histórico de cargos">
                  <thead class="border-b bg-neutral-100">
                    <tr class="h-10">
                      <th
                        scope="col"
                        class="table-header w-28 px-3 text-left"
                        [attr.aria-sort]="direction() === 'desc' ? 'descending' : 'ascending'"
                      >
                        <button
                          type="button"
                          [class]="
                            'inline-flex cursor-pointer items-center gap-1 uppercase ' + focusRing
                          "
                          [attr.aria-label]="
                            direction() === 'desc'
                              ? 'Período, del más reciente al más viejo. Cambiar orden'
                              : 'Período, del más viejo al más reciente. Cambiar orden'
                          "
                          (click)="toggleDirection()"
                        >
                          Período
                          <svg
                            lucideArrowDown
                            [size]="14"
                            aria-hidden="true"
                            class="transition-transform duration-150 motion-reduce:transition-none"
                            [class.rotate-180]="direction() === 'asc'"
                          ></svg>
                        </button>
                      </th>
                      <th scope="col" class="table-header px-3 text-left">Concepto</th>
                      <th scope="col" class="table-header w-32 px-3 text-left">Estado</th>
                      <th scope="col" class="table-header px-3 text-left">Detalle</th>
                      <th scope="col" class="table-header w-32 px-3 text-right">Importe</th>
                      <th scope="col" class="w-36 px-3"><span class="sr-only">Acciones</span></th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (charge of historyItems(); track charge.id) {
                      @let cancelled = charge.status === 'CANCELLED';
                      <tr
                        class="h-11 border-b border-neutral-100 last:border-b-0 hover:bg-neutral-100"
                        [class.text-neutral-400]="cancelled"
                      >
                        <td class="px-3 text-sm">{{ formatPeriod(charge.period) }}</td>
                        <td class="px-3 py-2 text-sm font-semibold wrap-anywhere">
                          {{ charge.description }}
                        </td>
                        <td class="px-3">
                          @if (cancelled) {
                            <span
                              class="inline-flex items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold text-neutral-600"
                            >
                              <svg lucideBan [size]="14" aria-hidden="true"></svg>
                              Anulado
                            </span>
                          } @else {
                            <span
                              class="inline-flex items-center gap-1 rounded-md border border-success-border bg-success-bg px-2 py-0.5 text-xs font-semibold text-success"
                            >
                              <svg lucideCircleCheck [size]="14" aria-hidden="true"></svg>
                              Pagado
                            </span>
                          }
                        </td>
                        <td
                          class="px-3 py-2 text-sm wrap-anywhere"
                          [class.text-neutral-500]="!cancelled"
                        >
                          {{ detail(charge) }}
                        </td>
                        <td
                          class="px-3 text-right text-sm font-semibold"
                          [class.line-through]="cancelled"
                        >
                          {{ formatMoney(charge.amount) }}
                        </td>
                        <td class="px-3 text-right">
                          @if (charge.status === 'PAID' && charge.paymentId !== null) {
                            <button
                              type="button"
                              [class]="
                                'inline-flex cursor-pointer items-center gap-1.5 text-sm font-semibold whitespace-nowrap text-neutral-900 underline-offset-2 hover:underline ' +
                                focusRing
                              "
                              (click)="viewReceipt(charge)"
                            >
                              <svg lucideReceipt [size]="16" aria-hidden="true"></svg>
                              Ver recibo
                            </button>
                          }
                        </td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>

              <div class="flex items-center justify-between gap-4">
                <div class="text-sm text-neutral-500" aria-live="polite">
                  @if (historyItems().length > 0) {
                    Mostrando
                    <span class="font-semibold text-neutral-900"
                      >{{ range().from }}–{{ range().to }}</span
                    >
                    de
                    <span class="font-semibold text-neutral-900">{{ historyTotal() }}</span>
                    {{ historyTotal() === 1 ? 'cargo' : 'cargos' }}
                  }
                </div>
                @if (pageCount() > 1) {
                  <nav aria-label="Páginas del histórico" class="flex items-center gap-1">
                    <button
                      type="button"
                      [class]="pageButton"
                      [disabled]="historyPage() === 0"
                      (click)="goTo(historyPage() - 1)"
                    >
                      <svg lucideChevronLeft [size]="16" aria-hidden="true"></svg>
                      Anterior
                    </button>
                    @for (link of pageLinks(); track $index) {
                      @if (link === 'gap') {
                        <span class="px-1 text-sm text-neutral-500" aria-hidden="true">…</span>
                      } @else {
                        <button
                          type="button"
                          [class]="
                            'h-8 min-w-8 rounded-md border px-3 text-sm font-semibold ' +
                            focusRing +
                            (link === historyPage()
                              ? ' border-neutral-900 bg-neutral-900 text-white'
                              : ' cursor-pointer border-neutral-300 bg-white hover:bg-neutral-100')
                          "
                          [attr.aria-current]="link === historyPage() ? 'page' : null"
                          [attr.aria-label]="'Página ' + (link + 1)"
                          (click)="goTo(link)"
                        >
                          {{ link + 1 }}
                        </button>
                      }
                    }
                    <button
                      type="button"
                      [class]="pageButton"
                      [disabled]="historyPage() >= pageCount() - 1"
                      (click)="goTo(historyPage() + 1)"
                    >
                      Siguiente
                      <svg lucideChevronRight [size]="16" aria-hidden="true"></svg>
                    </button>
                  </nav>
                }
              </div>
            }
          }
        }
      </section>
    }

    @if (cancelling(); as charge) {
      <app-charge-cancel-dialog
        [member]="member()"
        [charge]="charge"
        (changed)="reload()"
        (closed)="cancelling.set(null)"
      />
    }
    @if (receipt(); as charge) {
      <app-charge-action-dialog
        [member]="member()"
        [charge]="charge"
        (closed)="receipt.set(null)"
      />
    }
  `,
})
export class MemberCharges implements OnInit {
  private readonly api = inject(MemberChargesService);

  readonly member = input.required<MemberProfile>();
  readonly account = input<MemberAccountStatus | 'loading' | 'error'>('loading');
  /** Emitir cargos es de US-48: la ficha lleva a su pantalla con el socio cargado. */
  readonly issue = output<void>();
  readonly refreshAccount = output<void>();

  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPeriod = formatPeriod;
  protected readonly formatPerson = formatPerson;
  protected readonly accountSummary = computed(() => {
    const account = this.account();
    if (account === 'loading' || account === 'error') {
      return null;
    }
    const nextDueDate = this.pendingItems().reduce<string | null>(
      (oldest, { dueDate }) => oldest === null || dueDate < oldest ? dueDate : oldest,
      null,
    );
    return {
      style: MEMBER_ACCOUNT_STYLES[account.status],
      days: daysLabel(account.daysOverdue),
      noPending: account.status === 'UP_TO_DATE' && this.pendingStatus() === 'ready' && !nextDueDate,
      oldestDueDate: account.oldestDueDate,
      nextDueDate,
      dueToday: nextDueDate === todayIso(),
      grace: daysLabel(account.gracePeriodDays),
    };
  });

  protected readonly pendingStatus = signal<LoadStatus>('loading');
  private readonly pending = signal<PendingCharges | null>(null);
  protected readonly pendingItems = computed(() => this.pending()?.items ?? []);
  protected readonly totalDue = computed(() => this.pending()?.totalDue ?? 0);
  protected readonly billedTo = computed(() => this.pending()?.billedTo ?? null);
  protected readonly billedToRole = computed(() => {
    const relationship = this.billedTo()?.relationship?.trim();
    return relationship ? `${relationship}, responsable primario` : 'Responsable primario';
  });

  protected readonly showHistory = signal(false);
  protected readonly direction = signal<HistoryDirection>('desc');
  protected readonly historyStatus = signal<LoadStatus>('loading');
  private readonly history = signal<ChargeHistoryPage | null>(null);
  /** La página pedida; la que llegó puede quedar atrás mientras carga la nueva. */
  protected readonly historyPage = signal(0);
  protected readonly historyItems = computed(() => this.history()?.items ?? []);
  protected readonly historyTotal = computed(() => this.history()?.total ?? 0);
  protected readonly pageCount = computed(() => {
    const history = this.history();
    return history ? Math.ceil(history.total / history.size) : 0;
  });
  protected readonly range = computed(() => {
    const history = this.history();
    if (!history) {
      return { from: 0, to: 0 };
    }
    const from = history.page * history.size + 1;
    return { from, to: from + history.items.length - 1 };
  });
  /** La primera, la última y las vecinas de la actual; el resto se resume en `…`. */
  protected readonly pageLinks = computed<PageLink[]>(() => {
    const count = this.pageCount();
    const current = this.historyPage();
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

  protected readonly openMenuId = signal<number | null>(null);
  protected readonly cancelling = signal<CancellingCharge | null>(null);
  protected readonly receipt = signal<ChargeSummary | null>(null);

  /** Solo vale la última carga de cada parte. */
  private lastPendingLoad = 0;
  private lastHistoryLoad = 0;

  ngOnInit(): void {
    void this.loadPending();
  }

  protected async loadPending(): Promise<void> {
    const load = ++this.lastPendingLoad;
    // Después de anular, lo que ya se ve queda hasta que llega lo nuevo.
    if (this.pendingStatus() !== 'ready') {
      this.pendingStatus.set('loading');
    }
    try {
      const pending = await this.api.pending(this.member().id);
      if (load === this.lastPendingLoad) {
        this.pending.set(pending);
        this.pendingStatus.set('ready');
      }
    } catch {
      if (load === this.lastPendingLoad) {
        this.pending.set(null);
        this.pendingStatus.set('error');
      }
    }
  }

  protected async loadHistory(): Promise<void> {
    const load = ++this.lastHistoryLoad;
    // Al cambiar de página u orden, lo que ya se ve queda hasta que llega lo nuevo.
    if (this.historyStatus() !== 'ready') {
      this.historyStatus.set('loading');
    }
    try {
      const page = await this.api.history(this.member().id, this.direction(), this.historyPage());
      if (load === this.lastHistoryLoad) {
        this.history.set(page);
        this.historyStatus.set('ready');
      }
    } catch {
      if (load === this.lastHistoryLoad) {
        this.history.set(null);
        this.historyStatus.set('error');
      }
    }
  }

  /** Un cargo dejó de estar pendiente: se actualizan las dos listas. */
  protected reload(): void {
    this.refreshAccount.emit();
    void this.loadPending();
    if (this.showHistory()) {
      void this.loadHistory();
    }
  }

  /** Al mostrarlo arranca siempre en la primera página, del período más reciente al más viejo. */
  protected toggleHistory(): void {
    this.closeMenu();
    const show = !this.showHistory();
    this.showHistory.set(show);
    this.lastHistoryLoad++;
    this.history.set(null);
    this.historyStatus.set('loading');
    if (show) {
      this.direction.set('desc');
      this.historyPage.set(0);
      void this.loadHistory();
    }
  }

  protected toggleDirection(): void {
    this.direction.update((direction) => (direction === 'desc' ? 'asc' : 'desc'));
    this.historyPage.set(0);
    void this.loadHistory();
  }

  protected goTo(page: number): void {
    if (page < 0 || page >= this.pageCount() || page === this.historyPage()) {
      return;
    }
    this.historyPage.set(page);
    void this.loadHistory();
  }

  /** "Pagado el 05/08/2026" o "Anulado el 14/04/2026 · motivo". */
  protected detail(charge: HistoryCharge): string {
    if (charge.status === 'PAID') {
      return charge.paidOn ? `Pagado el ${formatDate(charge.paidOn)}` : 'Pagado';
    }
    const on = charge.cancelledOn ? `Anulado el ${formatDate(charge.cancelledOn)}` : 'Anulado';
    const reason = charge.cancelledReason?.trim();
    return reason ? `${on} · ${reason}` : on;
  }

  protected cancelCharge(charge: PendingCharge): void {
    this.closeMenu();
    this.cancelling.set({
      id: charge.id,
      concept: chargeConcept(charge),
      period: formatPeriod(charge.period),
      amount: charge.amount,
    });
  }

  protected viewReceipt(charge: HistoryCharge): void {
    this.receipt.set({
      id: charge.id,
      period: formatPeriod(charge.period),
      description: charge.description,
      amount: charge.amount,
      paymentId: charge.paymentId,
    });
  }

  // ---- Menú de cada cargo pendiente ---------------------------------------

  protected toggleMenu(id: number, event: Event): void {
    event.stopPropagation();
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
}
