import { Component, input } from '@angular/core';
import { LucideCalendarClock } from '@lucide/angular';
import { formatDate } from '../../shared/format/date';

@Component({
  selector: 'app-scheduled-enrollment-end-badge',
  imports: [LucideCalendarClock],
  host: {
    class:
      'inline-flex items-center gap-1 rounded-md border border-warning-border bg-warning-bg px-2 py-0.5 text-xs font-semibold whitespace-nowrap text-warning',
  },
  template: `
    <svg lucideCalendarClock [size]="14" aria-hidden="true" class="flex-none"></svg>
    Baja programada el {{ formatDate(endedOn()) }}
  `,
})
export class ScheduledEnrollmentEndBadge {
  readonly endedOn = input.required<string>();
  protected readonly formatDate = formatDate;
}
