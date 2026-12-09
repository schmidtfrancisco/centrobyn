import { Component, computed, input, output } from '@angular/core';
import { LucideX } from '@lucide/angular';
import { formatPerson } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import { UnderConstruction } from '../../shared/under-construction/under-construction';
import { ACTION_DIALOGS, TeacherDialogId } from './teacher-actions';
import { TeacherProfile } from './teachers.service';

/**
 * Modal provisorio de una acción de la ficha, con el profesor ya cargado. Cada
 * acción es de otra historia, que lo reemplaza por el suyo.
 */
@Component({
  selector: 'app-teacher-action-dialog',
  imports: [Modal, UnderConstruction, LucideX],
  template: `
    <app-modal
      [title]="dialog().title"
      [icon]="dialog().icon"
      [iconSize]="16"
      (closed)="closed.emit()"
    >
      <div class="flex flex-col gap-1 rounded-lg border bg-neutral-50 p-4">
        <div class="data-label">Profesor</div>
        <div class="text-sm wrap-anywhere">{{ formatPerson(teacher().person) }}</div>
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
export class TeacherActionDialog {
  readonly action = input.required<TeacherDialogId>();
  readonly teacher = input.required<TeacherProfile>();
  readonly closed = output<void>();

  protected readonly formatPerson = formatPerson;
  protected readonly dialog = computed(() => ACTION_DIALOGS[this.action()]);
}
