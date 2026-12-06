import { Component, computed, input } from '@angular/core';
import { LucideDynamicIcon, LucideTrophy } from '@lucide/angular';
import { TablerIconComponent } from '@tabler/icons-angular';
import { DISCIPLINE_ICONS } from './discipline-icons';

/**
 * Ícono de una disciplina a partir de su clave (`familia:nombre`), pintado con
 * su color. Sin color, toma el del texto que acompaña. Va siempre junto al
 * nombre de la disciplina, así que es decorativo.
 */
@Component({
  selector: 'app-discipline-icon',
  imports: [LucideDynamicIcon, TablerIconComponent],
  host: {
    class: 'flex flex-none',
    'aria-hidden': 'true',
    '[style.color]': 'color()',
  },
  template: `
    @let option = resolved();
    @if ('tabler' in option) {
      <tabler-icon class="flex" [icon]="option.tabler" [size]="size()" />
    } @else {
      <svg [lucideIcon]="option.lucide" [size]="size()"></svg>
    }
  `,
})
export class DisciplineIcon {
  readonly icon = input.required<string>();
  readonly color = input<string | null>(null);
  readonly size = input(16);

  /** Una clave fuera de la lista no rompe la pantalla: se ve un trofeo. */
  protected readonly resolved = computed(
    () => DISCIPLINE_ICONS.get(this.icon()) ?? { key: this.icon(), lucide: LucideTrophy },
  );
}
