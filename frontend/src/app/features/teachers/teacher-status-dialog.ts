import { Component, computed, inject, input, output, signal } from '@angular/core';
import { LucideBan, LucideCircleX, LucidePower, LucideRotateCcw, LucideX } from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { formatPerson } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import { joinRoles } from './other-roles';
import { ActiveGroup, TeacherProfile, TeacherRole, TeachersService } from './teachers.service';

const ROLE_LABELS: Record<TeacherRole, string> = { HEAD: 'Titular', ASSISTANT: 'Ayudante' };

/**
 * Modal «Desactivar profesor» y «Reactivar profesor» (US-25). Desactivar no
 * toca a la persona ni sus asignaciones; si el profesor dicta algún grupo
 * vigente, el servidor lo rechaza y el modal lista esos grupos.
 */
@Component({
  selector: 'app-teacher-status-dialog',
  imports: [DisciplineIcon, Modal, LucideCircleX, LucidePower, LucideRotateCcw, LucideX],
  template: `
    @if (blockedBy(); as groups) {
      <app-modal
        title="No se puede desactivar"
        size="confirm"
        [icon]="icons.blocked"
        [iconSize]="16"
        (closed)="closed.emit()"
      >
        <p class="text-sm text-pretty">
          <span class="font-semibold">{{ name() }}</span> está asignado a estos grupos activos:
        </p>
        <ul
          aria-label="Grupos activos"
          class="flex flex-none flex-col overflow-hidden rounded-md border"
        >
          @for (group of groups; track group.id) {
            <li class="flex items-center gap-2 border-b px-4 py-3 text-sm last:border-b-0">
              <app-discipline-icon
                [icon]="group.discipline.icon"
                [color]="group.discipline.colorHex"
              />
              <span class="min-w-0 wrap-anywhere">
                {{ group.discipline.name }} · {{ group.name }}
                <span class="text-neutral-500">({{ roleLabels[group.role] }})</span>
              </span>
            </li>
          }
        </ul>
        <p class="text-sm text-pretty">
          Para desactivarlo, primero quitalo de esos grupos desde la solapa Grupos o desde la ficha
          de cada grupo.
        </p>
        <button modal-footer type="button" [class]="secondaryButton" (click)="closed.emit()">
          <svg lucideX [size]="16" aria-hidden="true"></svg>
          Cerrar
        </button>
      </app-modal>
    } @else {
      <app-modal
        size="confirm"
        [title]="action() === 'deactivate' ? 'Desactivar profesor' : 'Reactivar profesor'"
        [icon]="action() === 'deactivate' ? icons.deactivate : icons.reactivate"
        [iconSize]="16"
        (closed)="closed.emit()"
      >
        @if (action() === 'deactivate') {
          <p class="text-sm text-pretty">
            <span class="font-semibold">{{ name() }}</span> deja de ofrecerse para armar grupos. Sus
            datos se conservan y se puede reactivar cuando haga falta.
          </p>
          @if (otherRoles(); as roles) {
            <p class="text-sm text-pretty">
              Sigue siendo {{ roles }}:
              {{ rolesCount() === 1 ? 'ese rol no cambia' : 'esos roles no cambian' }}.
            </p>
          }
        } @else {
          <p class="text-sm text-pretty">
            <span class="font-semibold">{{ name() }}</span> vuelve a ofrecerse para armar grupos.
            Sus asignaciones anteriores siguen como estaban.
          </p>
        }

        @if (failed()) {
          <div
            role="alert"
            class="flex gap-2 rounded-lg border border-danger-border bg-danger-bg p-3 text-sm text-danger"
          >
            <svg lucideCircleX [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
            <span>
              No pudimos {{ action() === 'deactivate' ? 'desactivar' : 'reactivar' }} al profesor.
              Probá de nuevo en unos minutos.
            </span>
          </div>
        }

        <ng-container modal-footer>
          <button type="button" [class]="secondaryButton" (click)="closed.emit()">
            <svg lucideX [size]="16" aria-hidden="true"></svg>
            Cancelar
          </button>
          @if (action() === 'deactivate') {
            <button
              type="button"
              class="inline-flex h-10 items-center gap-2 rounded-md border border-danger bg-white px-4 text-sm font-semibold whitespace-nowrap text-danger enabled:cursor-pointer enabled:hover:bg-danger-bg enabled:active:bg-danger-border disabled:cursor-not-allowed disabled:opacity-50"
              [disabled]="saving()"
              (click)="confirm()"
            >
              @if (saving()) {
                <span
                  class="inline-block size-3.5 animate-spin rounded-full border-2 border-danger/35 border-t-danger"
                  aria-hidden="true"
                ></span>
              } @else {
                <svg lucidePower [size]="16" aria-hidden="true"></svg>
              }
              Desactivar
            </button>
          } @else {
            <button
              type="button"
              class="inline-flex h-10 items-center gap-2 rounded-md border border-neutral-900 bg-neutral-900 px-4 text-sm font-semibold whitespace-nowrap text-white enabled:cursor-pointer enabled:hover:bg-neutral-700 disabled:cursor-not-allowed disabled:opacity-50"
              [disabled]="saving()"
              (click)="confirm()"
            >
              @if (saving()) {
                <span
                  class="inline-block size-3.5 animate-spin rounded-full border-2 border-white/35 border-t-white"
                  aria-hidden="true"
                ></span>
              } @else {
                <svg lucideRotateCcw [size]="16" aria-hidden="true"></svg>
              }
              Reactivar
            </button>
          }
        </ng-container>
      </app-modal>
    }
  `,
})
export class TeacherStatusDialog {
  private readonly api = inject(TeachersService);

  readonly action = input.required<'deactivate' | 'reactivate'>();
  readonly teacher = input.required<TeacherProfile>();
  /** El profesor con su nuevo estado. */
  readonly changed = output<TeacherProfile>();
  readonly closed = output<void>();

  protected readonly icons = {
    deactivate: LucidePower,
    reactivate: LucideRotateCcw,
    blocked: LucideBan,
  };
  protected readonly roleLabels = ROLE_LABELS;
  protected readonly secondaryButton =
    'inline-flex h-10 cursor-pointer items-center gap-2 rounded-md border border-neutral-300 bg-white px-4 text-sm font-semibold whitespace-nowrap hover:border-neutral-900 hover:bg-neutral-100';

  protected readonly saving = signal(false);
  protected readonly failed = signal(false);
  /** Los grupos vigentes por los que el servidor rechazó la desactivación. */
  protected readonly blockedBy = signal<ActiveGroup[] | null>(null);

  protected readonly name = computed(() => formatPerson(this.teacher().person));
  protected readonly rolesCount = computed(() => this.teacher().otherRoles.length);
  protected readonly otherRoles = computed(() => joinRoles(this.teacher().otherRoles));

  protected async confirm(): Promise<void> {
    this.saving.set(true);
    this.failed.set(false);
    try {
      const id = this.teacher().id;
      const teacher =
        this.action() === 'deactivate'
          ? await this.api.deactivate(id)
          : await this.api.reactivate(id);
      this.changed.emit(teacher);
    } catch (error) {
      const problem = asProblem(error);
      if (problem?.code === 'TEACHER_HAS_ACTIVE_GROUPS') {
        this.blockedBy.set((problem.details?.['groups'] as ActiveGroup[] | undefined) ?? []);
      } else {
        this.failed.set(true);
      }
    } finally {
      this.saving.set(false);
    }
  }
}
