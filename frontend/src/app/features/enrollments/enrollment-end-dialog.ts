import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import {
  LucideCalendar,
  LucideCalendarDays,
  LucideCircleX,
  LucideClock,
  LucideLoaderCircle,
  LucideUserMinus,
  LucideUserRound,
  LucideX,
} from '@lucide/angular';
import { DateField } from '../../shared/date-field/date-field';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { FieldError } from '../../shared/field-error/field-error';
import { formatDate, parseDate, todayIso } from '../../shared/format/date';
import { formatMemberNumber, formatPerson } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import { beforeEnrollmentMessage, endRejectionOf } from './enrollment-messages';
import { EnrollmentsService } from './enrollments.service';

/** Lo que hace falta del socio: el modal se abre desde su ficha y desde la del grupo. */
export interface EndingMember {
  memberNumber: number;
  person: { firstName: string; lastName: string };
}

export interface EndingEnrollment {
  /** El de la inscripción. */
  id: number;
  enrolledOn: string;
  /** La baja ya programada, que se puede cambiar; `null` si no tiene. */
  endedOn: string | null;
  group: { name: string; discipline: { name: string; icon: string; colorHex: string | null } };
}

/**
 * Modal de la baja de una inscripción vigente (US-30). Propone la fecha de
 * hoy; con una posterior, la baja queda programada y la inscripción sigue
 * activa hasta el día anterior. Si ya tenía una baja programada, sirve para
 * cambiarle la fecha. Los cargos emitidos no se tocan.
 */
@Component({
  selector: 'app-enrollment-end-dialog',
  imports: [
    DateField,
    DisciplineIcon,
    FieldError,
    Modal,
    LucideCalendar,
    LucideCalendarDays,
    LucideCircleX,
    LucideClock,
    LucideLoaderCircle,
    LucideUserMinus,
    LucideUserRound,
    LucideX,
  ],
  template: `
    @let button =
      'inline-flex h-10 items-center justify-center gap-2 rounded-md px-4 text-sm font-semibold whitespace-nowrap enabled:cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900';
    @let group = enrollment().group;
    <app-modal
      size="confirm"
      [title]="scheduledEnd() ? 'Cambiar la fecha de baja' : 'Dar de baja la inscripción'"
      [icon]="scheduledEnd() ? calendarIcon : endIcon"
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
        <div data-testid="ending-member" class="flex items-center gap-3 border-b px-4 py-3">
          <span
            class="flex size-9 flex-none items-center justify-center rounded-full bg-neutral-100"
          >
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
        <div data-testid="ending-group" class="flex items-center gap-3 px-4 py-3">
          <span class="flex size-9 flex-none items-center justify-center">
            <app-discipline-icon
              [icon]="group.discipline.icon"
              [color]="group.discipline.colorHex"
              [size]="24"
            />
          </span>
          <div class="flex min-w-0 flex-col gap-0.5">
            <div class="text-sm font-semibold wrap-anywhere">{{ group.name }}</div>
            <div class="text-xs text-neutral-500">{{ group.discipline.name }}</div>
            <div class="flex items-center gap-1.5 text-xs text-neutral-500">
              <svg
                lucideCalendarDays
                [size]="14"
                aria-hidden="true"
                class="flex-none text-neutral-400"
              ></svg>
              Inscripto desde {{ formatDate(enrollment().enrolledOn) }}
            </div>
            @if (scheduledEnd(); as scheduled) {
              <div class="flex items-center gap-1.5 text-xs font-semibold text-warning">
                <svg lucideClock [size]="14" aria-hidden="true" class="flex-none"></svg>
                Baja programada para el {{ formatDate(scheduled) }}
              </div>
            }
          </div>
        </div>
      </div>

      @if (!blocked()) {
        <form
          id="enrollment-end-form"
          class="flex flex-none flex-col gap-1.5"
          novalidate
          (submit)="submit($event)"
        >
          <label for="baja-fecha" class="field-label">Fecha de baja</label>
          <app-date-field
            inputId="baja-fecha"
            label="la fecha de baja"
            describedBy="baja-fecha-ayuda baja-fecha-error"
            [invalid]="!!dateError()"
            [disabled]="saving()"
            [value]="date()"
            (valueChange)="editDate($event)"
          />
          <div id="baja-fecha-ayuda" role="status" class="contents">
            @if (scheduledNotice(); as notice) {
              <div class="flex items-start gap-1.5 text-xs text-pretty text-neutral-500">
                <svg lucideClock [size]="14" aria-hidden="true" class="mt-px flex-none"></svg>
                <span>{{ notice }}</span>
              </div>
            }
          </div>
          <div role="alert" class="contents">
            <app-field-error errorId="baja-fecha-error" [message]="dateError()" />
          </div>
        </form>
      }

      <ng-container modal-footer>
        <button
          type="button"
          [class]="
            button +
            ' border border-neutral-200 bg-white text-neutral-900 enabled:hover:border-neutral-300 enabled:hover:bg-neutral-100'
          "
          [disabled]="saving()"
          (click)="close()"
        >
          <svg lucideX [size]="16" aria-hidden="true"></svg>
          {{ blocked() ? 'Cerrar' : 'Cancelar' }}
        </button>
        @if (!blocked()) {
          <button
            type="submit"
            form="enrollment-end-form"
            [disabled]="!canConfirm()"
            [class]="
              button +
              (scheduledEnd()
                ? ' bg-neutral-900 text-white enabled:hover:bg-neutral-700'
                : ' border border-danger bg-white text-danger enabled:hover:bg-danger-bg enabled:active:bg-danger-border')
            "
          >
            @if (saving()) {
              <svg lucideLoaderCircle [size]="16" aria-hidden="true" class="animate-spin"></svg>
              {{ scheduledEnd() ? 'Cambiando fecha…' : 'Dando de baja…' }}
            } @else if (scheduledEnd()) {
              <svg lucideCalendar [size]="16" aria-hidden="true"></svg>
              Cambiar fecha
            } @else {
              <svg lucideUserMinus [size]="16" aria-hidden="true"></svg>
              Dar de baja
            }
          </button>
        }
      </ng-container>
    </app-modal>
  `,
})
export class EnrollmentEndDialog implements OnInit {
  private readonly api = inject(EnrollmentsService);

  readonly member = input.required<EndingMember>();
  readonly enrollment = input.required<EndingEnrollment>();

  /** La inscripción cambió, por esta baja o por otra anterior: hay que volver a pedir la lista. */
  readonly changed = output<void>();
  readonly closed = output<void>();

  protected readonly endIcon = LucideUserMinus;
  protected readonly calendarIcon = LucideCalendar;
  protected readonly formatDate = formatDate;
  protected readonly formatMemberNumber = formatMemberNumber;
  protected readonly formatPerson = formatPerson;

  protected readonly date = signal('');
  protected readonly dateError = signal<string | null>(null);
  protected readonly failure = signal<string | null>(null);
  /** Ya no hay nada que dar de baja: solo queda cerrar. */
  protected readonly blocked = signal(false);
  protected readonly saving = signal(false);

  protected readonly scheduledEnd = computed(() => this.enrollment().endedOn);
  protected readonly canConfirm = computed(() => !this.dateError() && !this.saving());

  /** Con una fecha posterior a hoy, hasta cuándo sigue inscripto. */
  protected readonly scheduledNotice = computed(() => {
    const date = parseDate(this.date());
    if (this.dateError() || date === null || date === 'invalid' || date <= todayIso()) {
      return null;
    }
    return `Baja programada: sigue inscripto y cuenta en el cupo hasta el día anterior; el ${formatDate(date)} ya no figura.`;
  });

  ngOnInit(): void {
    this.date.set(formatDate(this.scheduledEnd() ?? todayIso()));
  }

  protected editDate(date: string): void {
    this.date.set(date);
    this.dateError.set(null);
  }

  protected async submit(event: Event): Promise<void> {
    event.preventDefault();
    if (!this.canConfirm()) {
      return;
    }
    this.failure.set(null);
    const endedOn = this.readDate();
    if (!endedOn) {
      return;
    }
    this.saving.set(true);
    try {
      await this.api.end(this.enrollment().id, endedOn);
      this.saving.set(false);
      this.changed.emit();
      this.closed.emit();
    } catch (error) {
      this.saving.set(false);
      this.reject(error);
    }
  }

  private readDate(): string | null {
    const date = parseDate(this.date());
    const { enrolledOn } = this.enrollment();
    if (date === null) {
      this.dateError.set('Ingresá la fecha de baja.');
    } else if (date === 'invalid') {
      this.dateError.set('Ingresá una fecha válida (DD/MM/AAAA).');
    } else if (date < enrolledOn) {
      this.dateError.set(beforeEnrollmentMessage(enrolledOn));
    } else {
      return date;
    }
    return null;
  }

  private reject(error: unknown): void {
    const { kind, message } = endRejectionOf(error);
    if (kind === 'date') {
      this.dateError.set(message);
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
