import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { Panel } from './panel';

describe('Panel', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [Panel],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
  });

  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    vi.useRealTimers();
  });

  it('shows the club date, quick links, and the six monthly counts from the API', async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2026-12-21T02:30:00Z'));
    const fixture = TestBed.createComponent(Panel);
    const page: HTMLElement = fixture.nativeElement;
    fixture.detectChanges();

    expect(page.textContent).toContain('Domingo 20 de diciembre de 2026');
    expect(Array.from(page.querySelectorAll('nav a'), (link) => link.getAttribute('href'))).toEqual(
      ['/socios/nuevo', '/cobros/nuevo', '/facturacion'],
    );
    expect(Array.from(page.querySelectorAll('nav a span'), (label) => label.textContent)).toEqual([
      'Alta en el padrón',
      'Cobranza en mostrador',
    ]);

    TestBed.inject(HttpTestingController)
      .expectOne({ method: 'GET', url: '/api/dashboard' })
      .flush({
        activeMembers: 42,
        newMembersThisMonth: 4,
        chargesDueSoon: 7,
        activeMembersByMonth: [0, 10, 20, 30, 40, 42].map((count, index) => ({
          month: `2026-${String(index + 7).padStart(2, '0')}`,
          count,
        })),
      });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page.textContent).toContain('+4 este mes');
    expect(page.querySelector('h2')?.nextElementSibling?.textContent?.trim()).toBe('42');
    expect(page.querySelectorAll('h2')[1].nextElementSibling?.textContent?.trim()).toBe('7');
    const bars = Array.from(page.querySelectorAll('ol li'));
    expect(bars.map((bar) => bar.querySelector('.tabular-nums')?.textContent)).toEqual([
      '0',
      '10',
      '20',
      '30',
      '40',
      '42',
    ]);
    expect(bars[0].textContent).toContain('Julio de 2026');
    expect(bars[5].textContent).toContain('Diciembre de 2026');
  });

  it('keeps the shortcuts available when loading fails and lets the user retry', async () => {
    const fixture = TestBed.createComponent(Panel);
    const page: HTMLElement = fixture.nativeElement;
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/dashboard').flush(null, { status: 500, statusText: 'Server Error' });
    await fixture.whenStable();

    expect(page.querySelector('[role="alert"]')?.textContent).toContain(
      'No se pudo cargar el panel.',
    );
    expect(page.querySelectorAll('nav a')).toHaveLength(3);
    page.querySelector('button')?.click();
    http.expectOne('/api/dashboard').flush({
      activeMembers: 0,
      newMembersThisMonth: 0,
      chargesDueSoon: 0,
      activeMembersByMonth: [],
    });
    await fixture.whenStable();

    expect(page.querySelector('[role="alert"]')).toBeNull();
    expect(page.textContent).toContain('+0 este mes');
  });
});
