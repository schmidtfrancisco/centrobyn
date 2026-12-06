import { TestBed } from '@angular/core/testing';
import { DisciplineIcon } from './discipline-icon';
import { DISCIPLINE_ICONS, DISCIPLINE_ICON_GROUPS } from './discipline-icons';

describe('DisciplineIcon', () => {
  async function render(icon: string, color: string | null = null): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(DisciplineIcon);
    fixture.componentRef.setInput('icon', icon);
    fixture.componentRef.setInput('color', color);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('la lista tiene los 99 íconos, sin repetir', () => {
    expect(DISCIPLINE_ICON_GROUPS.flatMap((group) => group.icons)).toHaveLength(99);
    expect(DISCIPLINE_ICONS.size).toBe(99);
  });

  it('cada clave de la lista tiene su dibujo', async () => {
    for (const key of DISCIPLINE_ICONS.keys()) {
      expect((await render(key)).querySelector('svg')!.children.length, key).toBeGreaterThan(0);
    }
  });

  it('se pinta con el color de la disciplina', async () => {
    expect((await render('tabler:karate', '#15803D')).style.color).toBe('rgb(21, 128, 61)');
  });

  it('una clave desconocida no rompe la pantalla', async () => {
    expect((await render('otra:cosa')).querySelector('svg')).not.toBeNull();
  });
});
