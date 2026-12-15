import { Component, computed, input } from '@angular/core';
import { LucideTriangleAlert, LucideUsers } from '@lucide/angular';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { DisciplineGroup } from '../discipline-groups/discipline-groups.service';
import { formatAgeRange } from '../member-categories/age-range';
import { groupLabel } from './enrollment-messages';

/** Lo que la inscripción necesita del grupo: lo tienen el del listado y el de la ficha. */
export type EnrollmentGroup = Pick<
  DisciplineGroup,
  'id' | 'name' | 'discipline' | 'minAge' | 'maxAge' | 'capacity' | 'activeEnrollments'
>;

/** Si una inscripción más lo deja excedido. Sin cupo, nunca. */
export function isFull(group: EnrollmentGroup): boolean {
  return group.capacity !== null && group.activeEnrollments >= group.capacity;
}

/** El grupo en la inscripción (US-29): disciplina, nombre, edades y ocupación. */
@Component({
  selector: 'app-group-summary',
  imports: [DisciplineIcon, LucideTriangleAlert, LucideUsers],
  host: { class: 'flex min-w-0 items-center gap-3' },
  template: `
    @let g = group();
    <app-discipline-icon [icon]="g.discipline.icon" [color]="g.discipline.colorHex" [size]="20" />
    <span class="flex min-w-0 flex-col gap-0.5">
      <span class="text-sm font-semibold wrap-anywhere">{{ label() }}</span>
      @if (ages(); as ages) {
        <span class="text-xs text-neutral-500">{{ ages }}</span>
      }
      <span class="flex flex-wrap items-center gap-2">
        <span class="inline-flex items-center gap-1.5 text-sm text-neutral-500">
          <svg lucideUsers [size]="14" aria-hidden="true"></svg>
          <span class="sr-only">Inscriptos: </span>{{ occupancy() }}
        </span>
        @if (full()) {
          <span
            class="inline-flex items-center gap-1 rounded-md border border-warning-border bg-warning-bg px-2 py-0.5 text-xs font-semibold whitespace-nowrap text-warning"
          >
            <svg lucideTriangleAlert [size]="14" aria-hidden="true"></svg>
            Completo
          </span>
        }
      </span>
    </span>
  `,
})
export class GroupSummary {
  readonly group = input.required<EnrollmentGroup>();

  protected readonly label = computed(() => groupLabel(this.group()));
  protected readonly ages = computed(() => formatAgeRange(this.group()));
  protected readonly full = computed(() => isFull(this.group()));
  protected readonly occupancy = computed(() => {
    const { activeEnrollments, capacity } = this.group();
    return capacity === null ? `${activeEnrollments}` : `${activeEnrollments} / ${capacity}`;
  });
}
