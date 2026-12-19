import {
  Component,
  ElementRef,
  afterNextRender,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import {
  LucideBan,
  LucideCircleX,
  LucideInfo,
  LucideLoaderCircle,
  LucideReceipt,
  LucideUserRound,
  LucideX,
} from '@lucide/angular';
import { FieldError } from '../../shared/field-error/field-error';
import { formatMoney } from '../../shared/format/money';
import { formatMemberNumber, formatPerson } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import { REASON_REQUIRED, cancelRejectionOf } from './charge-cancel-messages';
import { ChargeCancelService } from './charge-cancel.service';

export interface CancellingMember {
  memberNumber: number;
  person: { firstName: string; lastName: string };
}

export interface CancellingCharge {
  id: number;
  /** El concepto, sin el período. */
  concept: string;
  /** El período como se muestra en la pantalla de la que se abre. */
  period: string;
  amount: number;
}

/**
 * Confirmación para anular un cargo pendiente (US-46), con el motivo
 * obligatorio. Si mientras tanto se cobró, se anuló o entró en el débito, lo
 * informa y ya no deja confirmar.
 */
@Component({
  selector: 'app-charge-cancel-dialog',
  imports: [
    FieldError,
    Modal,
    LucideBan,
    LucideCircleX,
    LucideInfo,
    LucideLoaderCircle,
    LucideReceipt,
    LucideUserRound,
    LucideX,
  ],
  template: `
    @let button =
      'inline-flex h-10 items-center justify-center gap-2 rounded-md border bg-white px-4 text-sm font-semibold whitespace-nowrap enabled:cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900';
    @let circle = 'flex size-9 flex-none items-center justify-center rounded-full bg-neutral-100';
    <app-modal
      size="confirm"
      title="Anular cargo"
      [icon]="cancelIcon"
      [iconSize]="16"
      (closed)="close()"
    >
      @if (failure(); as failure) {
        <div
          role="alert"
          class="flex flex-none gap-2 rounded-lg border border-danger-border bg-danger-bg p-3 text-sm text-pretty text-danger"
        >
          <svg lucideCircleX [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
          <span>{{ failure }}</span>
        </div>
      }

      <div class="flex flex-none flex-col rounded-lg border bg-neutral-50">
        <div data-testid="cancelling-member" class="flex items-center gap-3 border-b px-4 py-3">
          <span [class]="circle">
            <svg lucideUserRound [size]="16" aria-hidden="true"></svg>
          </span>
          <div class="flex min-w-0 flex-col gap-0.5">
            <div class="text-sm font-semibold wrap-anywhere">
              {{ formatPerson(member().person) }}
            </div>
            <div class="text-xs text-neutral-500">
              Socio {{ formatMemberNumber(member().memberNumber) }}
            </div>
          </div>
        </div>
        <div data-testid="cancelling-charge" class="flex items-center gap-3 px-4 py-3">
          <span [class]="circle">
            <svg lucideReceipt [size]="16" aria-hidden="true"></svg>
          </span>
          <div class="flex min-w-0 flex-1 flex-col gap-0.5">
            <div class="text-sm font-semibold text-pretty wrap-anywhere">
              {{ charge().concept }}
            </div>
            <div class="text-xs text-neutral-500">Período {{ charge().period }}</div>
          </div>
          <div class="flex-none text-base font-semibold">{{ formatMoney(charge().amount) }}</div>
        </div>
      </div>

      <form
        id="charge-cancel-form"
        class="flex flex-none flex-col gap-1.5"
        novalidate
        (submit)="submit($event)"
      >
        <label for="anular-motivo" class="field-label">Motivo</label>
        <textarea
          #reasonInput
          id="anular-motivo"
          rows="3"
          maxlength="250"
          placeholder="Ej.: cargado dos veces por error"
          aria-required="true"
          aria-describedby="anular-motivo-error"
          class="min-h-[88px] w-full rounded-md border bg-white px-3 py-2.5 text-sm outline-none"
          [class]="
            reasonError()
              ? 'border-danger'
              : 'border-neutral-200 hover:border-neutral-300 focus:border-neutral-900'
          "
          [attr.aria-invalid]="!!reasonError()"
          [readOnly]="blocked() || saving()"
          [value]="reason()"
          (input)="editReason(reasonInput.value)"
          (blur)="leaveReason($event)"
        ></textarea>
        <div role="alert" class="contents">
          <app-field-error errorId="anular-motivo-error" [message]="reasonError()" />
        </div>
      </form>

      @if (!blocked()) {
        <div
          data-testid="cancel-consequence"
          class="flex flex-none gap-2 rounded-lg border border-info-border bg-info-bg p-3 text-sm text-pretty text-info"
        >
          <svg lucideInfo [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
          <span>
            El cargo deja de figurar como deuda. Si después hace falta, se puede volver a emitir.
          </span>
        </div>
      }

      <ng-container modal-footer>
        <button
          type="button"
          [class]="
            button +
            ' border-neutral-200 text-neutral-900 enabled:hover:border-neutral-300 enabled:hover:bg-neutral-100'
          "
          [disabled]="saving()"
          (click)="close()"
        >
          <svg lucideX [size]="16" aria-hidden="true"></svg>
          Cancelar
        </button>
        <button
          type="submit"
          form="charge-cancel-form"
          [disabled]="!canConfirm()"
          [class]="
            button +
            ' border-danger text-danger enabled:hover:bg-danger-bg enabled:active:bg-danger-border'
          "
        >
          @if (saving()) {
            <svg lucideLoaderCircle [size]="16" aria-hidden="true" class="animate-spin"></svg>
            Anulando cargo…
          } @else {
            <svg lucideBan [size]="16" aria-hidden="true"></svg>
            Anular cargo
          }
        </button>
      </ng-container>
    </app-modal>
  `,
})
export class ChargeCancelDialog {
  private readonly api = inject(ChargeCancelService);

  readonly member = input.required<CancellingMember>();
  readonly charge = input.required<CancellingCharge>();

  /** El cargo cambió, por esta anulación o por otra cosa: hay que volver a pedir la lista. */
  readonly changed = output<void>();
  readonly closed = output<void>();

  protected readonly cancelIcon = LucideBan;
  protected readonly formatMemberNumber = formatMemberNumber;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPerson = formatPerson;

  private readonly reasonInput = viewChild.required<ElementRef<HTMLTextAreaElement>>('reasonInput');

  protected readonly reason = signal('');
  protected readonly reasonError = signal<string | null>(null);
  protected readonly failure = signal<string | null>(null);
  /** El cargo ya no se puede anular: solo queda cerrar. */
  protected readonly blocked = signal(false);
  protected readonly saving = signal(false);

  protected readonly canConfirm = computed(
    () => this.reason().trim() !== '' && !this.reasonError() && !this.blocked() && !this.saving(),
  );

  constructor() {
    afterNextRender(() => this.reasonInput().nativeElement.focus());
  }

  protected editReason(reason: string): void {
    this.reason.set(reason);
    this.checkReason();
  }

  /**
   * Si el foco pasa a otro control (por ejemplo, Cancelar), no marca el error:
   * agrandaría el modal y correría el botón justo cuando se lo está tocando.
   */
  protected leaveReason(event: FocusEvent): void {
    if (!event.relatedTarget && !this.reasonError()) {
      this.checkReason();
    }
  }

  private checkReason(): void {
    this.reasonError.set(this.reason().trim() ? null : REASON_REQUIRED);
  }

  protected async submit(event: Event): Promise<void> {
    event.preventDefault();
    if (!this.canConfirm()) {
      return;
    }
    this.failure.set(null);
    this.saving.set(true);
    try {
      await this.api.cancel(this.charge().id, this.reason().trim());
      this.saving.set(false);
      this.changed.emit();
      this.closed.emit();
    } catch (error) {
      this.saving.set(false);
      this.reject(error);
    }
  }

  private reject(error: unknown): void {
    const { kind, message } = cancelRejectionOf(error);
    if (kind === 'reason') {
      this.reasonError.set(message);
      return;
    }
    this.failure.set(message);
    if (kind === 'blocked') {
      this.blocked.set(true);
      this.changed.emit();
    }
  }

  protected close(): void {
    if (!this.saving()) {
      this.closed.emit();
    }
  }
}
