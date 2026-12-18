import { Component, computed, input, output } from '@angular/core';
import { LucideBadgeDollarSign, LucideX } from '@lucide/angular';
import { formatDate } from '../../shared/format/date';
import { formatMemberNumber, formatPerson } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import { UnderConstruction } from '../../shared/under-construction/under-construction';

export interface EnrollmentDialogMember {
  memberNumber: number;
  person: { firstName: string; lastName: string };
}

export interface EnrollmentDialogEnrollment {
  /** El de la inscripción. */
  id: number;
  enrolledOn: string;
  group: { name: string; discipline: { name: string } };
}

/**
 * Modal provisorio del cambio de tarifa de una inscripción, con el socio y la
 * inscripción ya cargados. La US-100 lo reemplaza por el suyo.
 */
@Component({
  selector: 'app-enrollment-action-dialog',
  imports: [Modal, UnderConstruction, LucideX],
  template: `
    <app-modal
      title="Modificar tarifa asociada"
      [icon]="icon"
      [iconSize]="16"
      (closed)="closed.emit()"
    >
      <dl class="flex flex-col gap-3 rounded-lg border bg-neutral-50 p-4">
        <div class="flex flex-col gap-1">
          <dt class="data-label">Socio</dt>
          <dd class="text-sm">{{ memberLabel() }}</dd>
        </div>
        <div class="flex flex-col gap-1">
          <dt class="data-label">Actividad</dt>
          <dd class="text-sm">{{ enrollmentLabel() }}</dd>
        </div>
      </dl>
      <app-under-construction message="Esta acción todavía no está disponible." />
      <button
        modal-footer
        type="button"
        class="inline-flex h-10 cursor-pointer items-center justify-center gap-2 rounded-md border border-neutral-200 bg-white px-4 text-sm font-semibold text-neutral-900 hover:border-neutral-300 hover:bg-neutral-100"
        (click)="closed.emit()"
      >
        <svg lucideX [size]="16" aria-hidden="true"></svg>
        Cerrar
      </button>
    </app-modal>
  `,
})
export class EnrollmentActionDialog {
  readonly member = input.required<EnrollmentDialogMember>();
  readonly enrollment = input.required<EnrollmentDialogEnrollment>();
  readonly closed = output<void>();

  protected readonly icon = LucideBadgeDollarSign;
  protected readonly memberLabel = computed(() => {
    const member = this.member();
    return `${formatPerson(member.person)} · ${formatMemberNumber(member.memberNumber)}`;
  });
  protected readonly enrollmentLabel = computed(() => {
    const { group, enrolledOn } = this.enrollment();
    return `${group.name} · ${group.discipline.name} · Desde ${formatDate(enrolledOn)}`;
  });
}
