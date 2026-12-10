import { Component, input } from '@angular/core';
import { LucideShieldUser, LucideUserRound } from '@lucide/angular';
import { formatDocument } from '../../shared/format/person';
import { PersonResult } from '../members/members.service';

/** Documento de una persona del buscador, o que no lo tiene: `DNI 29.105.882`. */
export function personDocument(person: PersonResult): string {
  return person.documentNumber
    ? formatDocument(person.documentType, person.documentNumber)
    : 'Sin documento';
}

/** Los roles vigentes de una persona del buscador que importan al darla de alta como profesor. */
@Component({
  selector: 'app-person-badges',
  imports: [LucideShieldUser, LucideUserRound],
  host: { class: 'contents' },
  template: `
    @if (isMember() || person().isGuardian) {
      <div class="mt-1 flex flex-wrap gap-1.5">
        @if (isMember()) {
          <span [class]="badge">
            <svg lucideUserRound [size]="14" aria-hidden="true"></svg>
            Socio
          </span>
        }
        @if (person().isGuardian) {
          <span [class]="badge">
            <svg lucideShieldUser [size]="14" aria-hidden="true"></svg>
            Responsable
          </span>
        }
      </div>
    }
  `,
})
export class PersonBadges {
  readonly person = input.required<PersonResult>();

  protected readonly badge =
    'inline-flex h-[22px] items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-1.5 text-xs font-semibold whitespace-nowrap text-neutral-600';

  protected isMember(): boolean {
    return this.person().member?.status === 'ACTIVE';
  }
}
