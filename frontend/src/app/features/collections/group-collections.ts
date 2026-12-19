import { Component, OnInit, inject, input, signal } from '@angular/core';
import { LucideGraduationCap } from '@lucide/angular';
import { formatPerson } from '../../shared/format/person';
import { DisciplineGroup } from '../discipline-groups/discipline-groups.service';
import { CollectionCard } from './collection-card';
import { CollectionsList, currentMonth } from './collections-list';
import { CollectionsPanel } from './collections-panel';
import { CollectionsService, GroupCollections } from './collections.service';
import { RoleBadge } from './role-badge';

/**
 * Solapa Cobros de la ficha del grupo (US-103): lo cobrado en el mes elegido y
 * los profesores que lo dan hoy. Se pide cada vez que se abre.
 */
@Component({
  selector: 'app-group-collections',
  imports: [CollectionCard, CollectionsPanel, RoleBadge, LucideGraduationCap],
  host: { class: 'flex flex-none flex-col' },
  template: `
    <h2 class="sr-only">Cobros del grupo</h2>
    <app-collections-panel [list]="list" [month]="month()" (monthChanged)="changeMonth($event)">
      @if (list.data(); as data) {
        <div class="flex flex-col gap-4">
          <div class="flex flex-wrap items-center gap-x-4 gap-y-2 text-sm">
            <span class="flex items-center gap-2 font-semibold text-neutral-500">
              <svg lucideGraduationCap [size]="16" aria-hidden="true"></svg>
              Profesores
            </span>
            @for (teacher of data.teachers; track teacher.id) {
              @if (!$first) {
                <span aria-hidden="true" class="text-neutral-300">·</span>
              }
              <span class="inline-flex items-center gap-1.5">
                <span class="font-semibold wrap-anywhere">{{ formatPerson(teacher) }}</span>
                <app-role-badge [role]="teacher.role" />
              </span>
            } @empty {
              <span class="text-neutral-500">Sin profesor asignado</span>
            }
          </div>
          <app-collection-card
            [name]="data.group.name"
            [discipline]="group().discipline"
            [charges]="data"
          />
        </div>
      }
    </app-collections-panel>
  `,
})
export class GroupCollectionsTab implements OnInit {
  private readonly api = inject(CollectionsService);

  readonly group = input.required<DisciplineGroup>();

  protected readonly formatPerson = formatPerson;
  protected readonly month = signal(currentMonth());
  protected readonly list = new CollectionsList<GroupCollections>(
    () => this.api.ofGroup(this.group().id, this.month()),
    () => this.api.exportOfGroup(this.group().id, this.month()),
  );

  ngOnInit(): void {
    void this.list.load();
  }

  protected changeMonth(month: string): void {
    this.month.set(month);
    void this.list.load();
  }
}
