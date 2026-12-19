import { Component, input } from '@angular/core';
import { TeacherRole } from '../teachers/teachers.service';

/** Con qué rol da el grupo un profesor. */
@Component({
  selector: 'app-role-badge',
  host: {
    class:
      'inline-flex flex-none items-center rounded-md border px-2 py-0.5 text-xs font-semibold whitespace-nowrap',
    '[class]':
      "role() === 'HEAD' ? 'border-neutral-300 bg-neutral-100 text-neutral-900' : 'border-neutral-200 bg-white text-neutral-600'",
  },
  template: `{{ role() === 'HEAD' ? 'Titular' : 'Ayudante' }}`,
})
export class RoleBadge {
  readonly role = input.required<TeacherRole>();
}
