import { Component, computed, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { TeacherGroup, TeacherRole } from './teachers.service';

/** Cuántos grupos se ven en la fila; el resto, detrás de «+N». */
const VISIBLE_GROUPS = 2;

const ROLE_LABELS: Record<TeacherRole, string> = { HEAD: 'Titular', ASSISTANT: 'Ayudante' };

/**
 * Grupos de un profesor en su fila del listado, cada uno con su rol y el link a
 * su ficha. Los que no entran se ven al pasar el mouse por «+N» o al activarlo.
 * Van por encima del link que cubre la fila.
 */
@Component({
  selector: 'app-teacher-groups',
  imports: [DisciplineIcon, RouterLink],
  host: { class: 'flex min-w-0 items-center gap-1.5' },
  template: `
    @for (group of visible(); track group.id) {
      <a
        [routerLink]="['/grupos', group.id]"
        [title]="linkTitle(group)"
        class="relative z-10 inline-flex h-6 min-w-0 items-center gap-1.5 rounded-md border bg-white px-2 text-xs font-semibold whitespace-nowrap hover:border-neutral-300 hover:bg-neutral-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
      >
        <app-discipline-icon
          [icon]="group.discipline.icon"
          [color]="group.discipline.colorHex"
          [size]="14"
        />
        <span class="truncate">{{ group.name }}</span>
        <span class="font-normal text-neutral-500">({{ roleLabels[group.role] }})</span>
      </a>
    }
    @if (hidden().length; as count) {
      <!-- Abierto queda por encima de los grupos de las otras filas. -->
      <span
        class="relative inline-flex flex-none"
        [class]="open() ? 'z-20' : 'z-10'"
        (mouseenter)="open.set(true)"
        (mouseleave)="open.set(false)"
        (focusout)="onFocusOut($event)"
        (keydown.escape)="open.set(false)"
      >
        <button
          type="button"
          [attr.aria-label]="count === 1 ? '1 grupo más' : count + ' grupos más'"
          [attr.aria-expanded]="open()"
          class="inline-flex h-6 items-center rounded-md border bg-neutral-100 px-2 text-xs font-semibold text-neutral-600 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
          (click)="open.set(true)"
        >
          +{{ count }}
        </button>
        @if (open()) {
          <!-- La separación es relleno, para que el mouse llegue a la lista sin que se cierre. -->
          <div
            class="absolute right-0"
            [class]="openUp() ? 'bottom-full pb-1.5' : 'top-full pt-1.5'"
          >
            <div
              data-more-groups
              class="flex flex-col gap-1.5 rounded-lg border bg-white px-2.5 py-2 text-xs"
            >
              @for (group of hidden(); track group.id) {
                <a
                  [routerLink]="['/grupos', group.id]"
                  [title]="linkTitle(group)"
                  class="flex items-center gap-1.5 whitespace-nowrap underline-offset-2 hover:underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
                >
                  <app-discipline-icon
                    [icon]="group.discipline.icon"
                    [color]="group.discipline.colorHex"
                    [size]="14"
                  />
                  <span class="font-semibold">{{ group.name }}</span>
                  <span class="text-neutral-500">({{ roleLabels[group.role] }})</span>
                </a>
              }
            </div>
          </div>
        }
      </span>
    }
  `,
})
export class TeacherGroups {
  readonly groups = input.required<TeacherGroup[]>();
  /** Que la lista de «+N» se abra hacia arriba (en la última fila). */
  readonly openUp = input(false);

  protected readonly roleLabels = ROLE_LABELS;
  protected readonly open = signal(false);
  protected readonly visible = computed(() => this.groups().slice(0, VISIBLE_GROUPS));
  protected readonly hidden = computed(() => this.groups().slice(VISIBLE_GROUPS));

  protected linkTitle(group: TeacherGroup): string {
    return `Ir a la ficha del grupo ${group.discipline.name} · ${group.name}`;
  }

  /** Se cierra cuando el foco sale de «+N» y su lista, no al pasar de uno a la otra. */
  protected onFocusOut(event: FocusEvent): void {
    const wrapper = event.currentTarget as HTMLElement;
    if (!wrapper.contains(event.relatedTarget as Node | null)) {
      this.open.set(false);
    }
  }
}
