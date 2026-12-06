import { Component, computed, model, signal } from '@angular/core';
import { LucideSearch, LucideSearchX } from '@lucide/angular';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { DISCIPLINE_ICON_GROUPS } from '../../shared/discipline-icon/discipline-icons';

/** Sin mayúsculas ni acentos: «futbol» encuentra «Fútbol». */
function fold(text: string): string {
  return text
    .normalize('NFD')
    .replace(/\p{Diacritic}/gu, '')
    .toLowerCase();
}

/** Ícono de la disciplina: la lista cerrada, agrupada por deporte, con buscador por deporte. */
@Component({
  selector: 'app-icon-field',
  imports: [DisciplineIcon, LucideSearch, LucideSearchX],
  host: { class: 'flex flex-col gap-1.5' },
  template: `
    <label for="discipline-icon" class="field-label">Ícono</label>
    <div class="flex flex-col gap-2">
      <div class="relative">
        <svg
          lucideSearch
          [size]="16"
          aria-hidden="true"
          class="pointer-events-none absolute top-3 left-3 text-neutral-500"
        ></svg>
        <input
          #searchInput
          id="discipline-icon"
          type="text"
          autocomplete="off"
          placeholder="Buscá un deporte"
          class="h-10 w-full rounded-md border border-neutral-200 bg-white pr-3 pl-9 text-sm outline-none placeholder:text-neutral-400 hover:border-neutral-300 focus:border-neutral-900"
          [value]="search()"
          (input)="search.set(searchInput.value)"
          (keydown.enter)="$event.preventDefault()"
        />
      </div>
      <div class="flex max-h-70 flex-col gap-4 overflow-y-auto rounded-lg border p-3">
        @for (group of groups(); track group.sport) {
          <div role="group" [attr.aria-label]="group.sport" class="flex flex-col gap-2">
            <div class="text-xs font-semibold text-neutral-500">{{ group.sport }}</div>
            <div class="grid grid-cols-[repeat(8,40px)] gap-2">
              @for (icon of group.icons; track icon.key) {
                <button
                  type="button"
                  class="flex size-10 cursor-pointer items-center justify-center rounded-md border text-neutral-600 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
                  [class]="
                    icon.key === value()
                      ? 'border-neutral-900 bg-neutral-100'
                      : 'border-neutral-200 bg-white hover:bg-neutral-100'
                  "
                  [attr.data-icon]="icon.key"
                  [attr.aria-label]="
                    group.icons.length > 1 ? group.sport + ', opción ' + ($index + 1) : group.sport
                  "
                  [attr.aria-pressed]="icon.key === value()"
                  (click)="value.set(icon.key)"
                >
                  <app-discipline-icon [icon]="icon.key" [size]="20" />
                </button>
              }
            </div>
          </div>
        } @empty {
          <div role="status" class="flex flex-col items-center gap-2 py-6 text-center">
            <span class="flex size-9 items-center justify-center rounded-full bg-neutral-100">
              <svg lucideSearchX [size]="16" aria-hidden="true" class="text-neutral-600"></svg>
            </span>
            <div class="text-base font-semibold">No encontramos ese deporte</div>
            <p class="text-sm text-neutral-500">
              Probá con otro nombre o elegí un ícono de «Otros».
            </p>
          </div>
        }
      </div>
    </div>
  `,
})
export class IconField {
  /** Clave del ícono elegido; `null` mientras no se eligió. */
  readonly value = model.required<string | null>();

  protected readonly search = signal('');

  protected readonly groups = computed(() => {
    const term = fold(this.search().trim());
    return DISCIPLINE_ICON_GROUPS.filter((group) => fold(group.sport).includes(term));
  });
}
