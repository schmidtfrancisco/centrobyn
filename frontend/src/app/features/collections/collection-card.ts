import { Component, computed, input } from '@angular/core';
import { LucideHandCoins } from '@lucide/angular';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { formatDate } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { formatPerson } from '../../shared/format/person';
import { TeacherRole } from '../teachers/teachers.service';
import { CollectedCharge, CollectedCharges } from './collections.service';
import { RoleBadge } from './role-badge';

/** El listado de un grupo: cuántos cobros tuvo en el mes, cuánto suman y cada uno. */
@Component({
  selector: 'app-collection-card',
  imports: [DisciplineIcon, RoleBadge, LucideHandCoins],
  host: { class: 'block flex-none overflow-hidden rounded-lg border bg-white' },
  template: `
    @let grid = 'grid grid-cols-[minmax(0,1fr)_160px_160px_160px] items-center gap-x-4 px-4';
    <div class="flex items-center justify-between gap-4 px-4 py-3.5">
      <div class="flex min-w-0 items-center gap-2">
        @if (discipline(); as discipline) {
          <app-discipline-icon
            [icon]="discipline.icon"
            [color]="discipline.colorHex"
            [size]="20"
            [title]="discipline.name"
          />
        }
        <h3 class="min-w-0 text-base font-semibold wrap-anywhere">{{ name() }}</h3>
        @if (role(); as role) {
          <app-role-badge [role]="role" />
        }
      </div>
      <div class="flex flex-none items-baseline gap-2 text-sm text-neutral-500 tabular-nums">
        <span>{{ count() }}</span>
        <span aria-hidden="true" class="text-neutral-400">·</span>
        <span>
          Total
          <span class="font-semibold text-neutral-900">{{
            formatMoney(charges().totalAmount)
          }}</span>
        </span>
      </div>
    </div>
    @if (charges().items.length) {
      <div role="table" [attr.aria-label]="'Cobros de ' + name()" class="border-t">
        <div role="row" [class]="'table-header h-10 bg-neutral-100 ' + grid">
          <div role="columnheader">Socio</div>
          <div role="columnheader">Fecha de pago</div>
          <div role="columnheader">Mes abonado</div>
          <div role="columnheader" class="text-right">Importe</div>
        </div>
        @for (item of charges().items; track item.chargeId) {
          <div
            role="row"
            [class]="'border-t py-3 text-sm tabular-nums hover:bg-neutral-100 ' + grid"
          >
            <div role="cell" class="font-semibold wrap-anywhere">
              {{ formatPerson(item.member) }}
            </div>
            <div role="cell">{{ formatDate(item.paidOn) }}</div>
            <div role="cell">
              {{ period(item) }}
              @if (note(item); as note) {
                <span class="text-xs text-neutral-500">· {{ note }}</span>
              }
            </div>
            <div role="cell" class="text-right font-semibold">{{ formatMoney(item.amount) }}</div>
          </div>
        }
      </div>
    } @else {
      <div class="flex flex-col items-center gap-2 border-t px-6 py-8 text-sm text-neutral-500">
        <svg lucideHandCoins [size]="16" aria-hidden="true"></svg>
        Sin cobros en este mes.
      </div>
    }
  `,
})
export class CollectionCard {
  readonly name = input.required<string>();
  /** `null` si no se sabe cuál es su ícono. */
  readonly discipline = input.required<{ name: string; icon: string; colorHex: string } | null>();
  readonly charges = input.required<CollectedCharges>();
  /** El del profesor, si se llega desde su ficha. */
  readonly role = input<TeacherRole | null>(null);

  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPerson = formatPerson;

  protected readonly count = computed(() => {
    const { count } = this.charges();
    return `${count} ${count === 1 ? 'cobro' : 'cobros'}`;
  });

  /** `08/2026`. */
  protected period({ period }: CollectedCharge): string {
    return `${String(period.month).padStart(2, '0')}/${period.year}`;
  }

  /** Si el mes abonado no es el del pago. */
  protected note({ paidOn, period }: CollectedCharge): string | null {
    const [year, month] = paidOn.split('-').map(Number);
    const difference = period.year * 12 + period.month - (year * 12 + month);
    return difference === 0 ? null : difference < 0 ? 'Atrasada' : 'Adelantada';
  }
}
