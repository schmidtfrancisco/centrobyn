import { Component, computed, inject, input, output, signal } from '@angular/core';
import {
  LucideCircleX,
  LucideClipboardX,
  LucideLoaderCircle,
  LucidePower,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { Modal } from '../../shared/modal/modal';
import { DisciplineGroup, DisciplineGroupsService } from './discipline-groups.service';
import { GroupStatusAction } from './group-actions';

@Component({
  selector: 'app-group-status-dialog',
  imports: [Modal, LucideCircleX, LucideClipboardX, LucideLoaderCircle, LucidePower, LucideX],
  templateUrl: './group-status-dialog.html',
})
export class GroupStatusDialog {
  private readonly api = inject(DisciplineGroupsService);

  readonly action = input.required<GroupStatusAction>();
  readonly group = input.required<DisciplineGroup>();
  readonly saved = output<DisciplineGroup>();
  readonly closeEnrollments = output<void>();
  readonly closed = output<void>();

  protected readonly icon = LucidePower;
  protected readonly deactivating = computed(() => this.action() === 'deactivate');
  protected readonly verb = computed(() => (this.deactivating() ? 'Desactivar' : 'Reactivar'));
  protected readonly title = computed(() => {
    const { name, discipline } = this.group();
    return `¿${this.verb()} ${discipline.name} · ${name}?`;
  });
  protected readonly saving = signal(false);
  protected readonly errorMessage = signal<string | null>(null);
  protected readonly blockingEnrollments = signal<number | null>(null);
  protected readonly disciplineInactive = signal(false);
  protected readonly blocker = computed(() => {
    const total = this.blockingEnrollments();
    if (total !== null) {
      const enrolled =
        total === 1 ? '1 socio sigue inscripto' : `${total} socios siguen inscriptos`;
      return `No se puede desactivar: ${enrolled} en este grupo (incluye bajas programadas que todavía no llegaron).`;
    }
    if (this.disciplineInactive()) {
      return `No se puede reactivar: la disciplina ${this.group().discipline.name} está desactivada. Reactivá primero la disciplina.`;
    }
    return null;
  });

  protected close(): void {
    if (!this.saving()) {
      this.closed.emit();
    }
  }

  protected async confirm(): Promise<void> {
    if (this.saving() || this.blocker()) {
      return;
    }
    this.saving.set(true);
    this.errorMessage.set(null);
    try {
      const { id } = this.group();
      const updated = await (this.deactivating()
        ? this.api.deactivate(id)
        : this.api.reactivate(id));
      this.saved.emit(updated);
    } catch (error) {
      const problem = asProblem(error);
      const total = problem?.details?.['activeEnrollments'];
      if (
        problem?.code === 'GROUP_HAS_ACTIVE_ENROLLMENTS' &&
        typeof total === 'number' &&
        total > 0
      ) {
        this.blockingEnrollments.set(total);
      } else if (problem?.code === 'DISCIPLINE_INACTIVE') {
        this.disciplineInactive.set(true);
      } else {
        this.errorMessage.set(
          problem?.title || `No pudimos ${this.verb().toLowerCase()} el grupo. Probá de nuevo.`,
        );
      }
    } finally {
      this.saving.set(false);
    }
  }
}
