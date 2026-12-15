import { Component, computed, input, output } from '@angular/core';
import { LucideX } from '@lucide/angular';
import { formatMemberNumber, formatPerson } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import { UnderConstruction } from '../../shared/under-construction/under-construction';
import { ACTION_DIALOGS, PendingMemberDialogId } from './member-actions';
import { MemberProfile } from './members.service';

/**
 * Modal provisorio de una acción de la ficha, con el socio ya cargado. Cada
 * acción es de otra historia, que lo reemplaza por el suyo.
 */
@Component({
  selector: 'app-member-action-dialog',
  imports: [Modal, UnderConstruction, LucideX],
  template: `
    <app-modal
      [title]="dialog().title"
      [icon]="dialog().icon"
      [iconSize]="16"
      (closed)="closed.emit()"
    >
      <div class="flex flex-col gap-1 rounded-lg border bg-neutral-50 p-4">
        <div class="data-label">Socio</div>
        <div class="text-sm">{{ memberLabel() }}</div>
      </div>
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
export class MemberActionDialog {
  readonly action = input.required<PendingMemberDialogId>();
  readonly member = input.required<MemberProfile>();
  readonly closed = output<void>();

  protected readonly dialog = computed(() => ACTION_DIALOGS[this.action()]);
  protected readonly memberLabel = computed(() => {
    const member = this.member();
    return `${formatPerson(member.person)} · ${formatMemberNumber(member.memberNumber)}`;
  });
}
