import { Component, OnInit, inject, input, output, signal } from '@angular/core';
import { LucideCircleX, LucideTrash2, LucideTriangleAlert, LucideX } from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { Modal } from '../../shared/modal/modal';
import { Account, AccountsService } from './accounts.service';

/** Dónde puede estar asignada una cuenta, tal como lo informa `ACCOUNT_IN_USE`. */
const USED_IN_LABELS: Record<string, string> = {
  BILLABLE_CONCEPT: 'conceptos cobrables',
  MEMBER_CATEGORY: 'categorías de socio',
  DISCIPLINE: 'disciplinas',
  DISCIPLINE_GROUP: 'grupos',
  FINANCIAL_ACCOUNT: 'cuentas financieras',
  PAYMENT_METHOD: 'medios de pago',
};

/** «a», «a y b», «a, b y c». */
function joinList(items: string[]): string {
  return items.length <= 1
    ? (items[0] ?? '')
    : `${items.slice(0, -1).join(', ')} y ${items.at(-1)}`;
}

/**
 * Modal «Eliminar cuenta». Pide confirmación; si la cuenta no se puede borrar
 * (hijas, movimientos o configuración), lo explica y el pie queda solo con «Cerrar».
 */
@Component({
  selector: 'app-account-delete-dialog',
  imports: [Modal, LucideCircleX, LucideTrash2, LucideTriangleAlert, LucideX],
  template: `
    <app-modal title="Eliminar cuenta" [icon]="icon" (closed)="closed.emit()">
      <div class="flex flex-col gap-0.5 rounded-lg border bg-neutral-50 px-4 py-3">
        <div class="text-sm font-semibold">
          Nº {{ account().numberCode }} · {{ account().name }}
        </div>
      </div>

      @if (blocked(); as message) {
        <div
          role="alert"
          class="flex items-start gap-3 rounded-lg border border-danger-border bg-danger-bg px-4 py-3 text-sm font-semibold text-pretty text-danger"
        >
          <svg lucideCircleX [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
          <span>{{ message }}</span>
        </div>
      } @else {
        <p class="text-sm text-pretty text-neutral-600">
          La cuenta sale del plan de cuentas y deja de estar disponible para imputar. Solo se puede
          eliminar si no tiene cuentas hijas, movimientos ni configuración que la use.
        </p>
        @if (failed()) {
          <div
            role="alert"
            class="flex items-start gap-3 rounded-lg border border-danger-border bg-danger-bg px-4 py-3 text-sm text-danger"
          >
            <svg lucideCircleX [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
            <span>No pudimos eliminar la cuenta. Probá de nuevo en unos minutos.</span>
          </div>
        }
        <div
          class="flex items-start gap-3 rounded-lg border border-warning-border bg-warning-bg px-4 py-3 text-sm font-semibold text-warning"
        >
          <svg lucideTriangleAlert [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
          <span>Esta acción no se puede deshacer.</span>
        </div>
      }

      <ng-container modal-footer>
        <button
          type="button"
          class="flex h-10 cursor-pointer items-center gap-2 rounded-md border bg-white px-4 text-sm font-semibold whitespace-nowrap hover:border-neutral-300 hover:bg-neutral-100"
          (click)="closed.emit()"
        >
          <svg lucideX [size]="16" aria-hidden="true"></svg>
          {{ blocked() ? 'Cerrar' : 'Cancelar' }}
        </button>
        @if (!blocked()) {
          <button
            type="button"
            class="flex h-10 items-center gap-2 rounded-md border border-danger bg-white px-4 text-sm font-semibold whitespace-nowrap text-danger outline-offset-2 focus-visible:outline-2 focus-visible:outline-danger enabled:cursor-pointer enabled:hover:bg-danger-bg enabled:active:bg-danger-border disabled:cursor-not-allowed disabled:opacity-50"
            [disabled]="deleting()"
            (click)="confirm()"
          >
            @if (deleting()) {
              <span
                class="inline-block size-3.5 animate-spin rounded-full border-2 border-danger/35 border-t-danger"
                aria-hidden="true"
              ></span>
            } @else {
              <svg lucideTrash2 [size]="16" aria-hidden="true"></svg>
            }
            Eliminar cuenta
          </button>
        }
      </ng-container>
    </app-modal>
  `,
})
export class AccountDeleteDialog implements OnInit {
  private readonly api = inject(AccountsService);

  readonly account = input.required<Account>();
  /** Cuántas hijas tiene, activas o inactivas: si tiene, ni se ofrece borrarla. */
  readonly childCount = input(0);

  readonly deleted = output<void>();
  readonly closed = output<void>();

  protected readonly icon = LucideTrash2;
  protected readonly blocked = signal<string | null>(null);
  protected readonly deleting = signal(false);
  protected readonly failed = signal(false);

  ngOnInit(): void {
    if (this.childCount() > 0) {
      this.blocked.set(this.childrenMessage(this.childCount()));
    }
  }

  protected async confirm(): Promise<void> {
    this.deleting.set(true);
    this.failed.set(false);
    try {
      await this.api.remove(this.account().id);
      this.deleted.emit();
    } catch (error) {
      const problem = asProblem(error);
      if (problem?.code === 'ACCOUNT_HAS_CHILDREN') {
        this.blocked.set(this.childrenMessage(this.childCount()));
      } else if (problem?.code === 'ACCOUNT_HAS_MOVEMENTS') {
        this.blocked.set(
          'No se puede eliminar: tiene movimientos registrados. Podés desactivarla en su lugar.',
        );
      } else if (problem?.code === 'ACCOUNT_IN_USE') {
        const usedIn = ((problem.details?.['usedIn'] as string[] | undefined) ?? []).map(
          (place) => USED_IN_LABELS[place] ?? place,
        );
        this.blocked.set(
          `No se puede eliminar: está asignada en ${joinList(usedIn)}. Podés desactivarla en su lugar.`,
        );
      } else {
        this.failed.set(true);
      }
    } finally {
      this.deleting.set(false);
    }
  }

  private childrenMessage(count: number): string {
    const children =
      count === 1 ? 'una cuenta hija' : count > 1 ? `${count} cuentas hijas` : 'cuentas hijas';
    return `No se puede eliminar: tiene ${children}. Podés desactivarla en su lugar.`;
  }
}
