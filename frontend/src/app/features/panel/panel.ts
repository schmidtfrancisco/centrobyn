import { HttpClient } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { CLUB_TIME_ZONE, monthName } from '../../shared/format/date';

interface Dashboard {
  activeMembers: number;
  newMembersThisMonth: number;
  chargesDueSoon: number;
  activeMembersByMonth: { month: string; count: number }[];
}

/** Fecha larga en castellano: "Lunes 30 de noviembre de 2026". */
function longDate(date: Date): string {
  const text = new Intl.DateTimeFormat('es-AR', {
    timeZone: CLUB_TIME_ZONE,
    weekday: 'long',
    day: 'numeric',
    month: 'long',
    year: 'numeric',
  })
    .format(date)
    .replace(',', '');
  return text.charAt(0).toUpperCase() + text.slice(1);
}

@Component({
  selector: 'app-panel',
  imports: [RouterLink],
  host: { class: 'flex flex-1 flex-col gap-6 short:gap-4' },
  template: `
    <div class="flex flex-col gap-1 border-b pb-6 short:pb-4">
      <h1 class="text-3xl font-semibold tracking-[-0.01em] short:text-2xl">Panel</h1>
      <div class="text-xs text-neutral-500">{{ today }}</div>
    </div>

    <div class="@container flex flex-col gap-6 short:gap-4">
      <nav aria-label="Accesos rápidos" class="grid gap-4 @2xl:grid-cols-3">
        <a
          routerLink="/socios/nuevo"
          class="flex flex-col gap-1 rounded-lg border border-neutral-900 bg-neutral-900 p-4 font-semibold text-white hover:bg-neutral-700 focus-visible:outline-2 focus-visible:outline-offset-2"
        >
          Nuevo socio
          <span class="text-xs font-normal text-neutral-300">Alta en el padrón</span>
        </a>
        <a
          routerLink="/cobros/nuevo"
          class="flex flex-col gap-1 rounded-lg border border-neutral-300 bg-white p-4 font-semibold hover:border-neutral-900 hover:bg-neutral-100 focus-visible:outline-2 focus-visible:outline-offset-2"
        >
          Registrar cobro
          <span class="text-xs font-normal text-neutral-500">Cobranza en mostrador</span>
        </a>
        <a
          routerLink="/facturacion"
          class="rounded-lg border border-neutral-300 bg-white p-4 font-semibold hover:border-neutral-900 hover:bg-neutral-100 focus-visible:outline-2 focus-visible:outline-offset-2"
          >Generar cuotas del mes</a
        >
      </nav>

      @if (dashboard(); as data) {
        <div class="grid gap-4 @lg:grid-cols-2 @2xl:gap-6">
          <section
            class="flex flex-col gap-2 rounded-lg border bg-white p-5 @2xl:p-8 short:@2xl:p-6"
          >
            <h2 class="subsection-title">Socios activos</h2>
            <p class="text-3xl font-semibold tracking-title tabular-nums">
              {{ number.format(data.activeMembers) }}
            </p>
            <p class="text-xs text-success tabular-nums">
              +{{ number.format(data.newMembersThisMonth) }} este mes
            </p>
          </section>
          <section
            class="flex flex-col gap-2 rounded-lg border bg-white p-5 @2xl:p-8 short:@2xl:p-6"
          >
            <h2 class="subsection-title">Cuotas por vencer</h2>
            <p class="text-3xl font-semibold tracking-title text-warning tabular-nums">
              {{ number.format(data.chargesDueSoon) }}
            </p>
            <p class="text-xs text-neutral-500">En los próximos 10 días</p>
          </section>
        </div>

        <section class="rounded-lg border bg-white p-5 @2xl:p-8 short:@2xl:p-6">
          <h2 class="text-xl font-semibold tracking-title">Socios activos, últimos 6 meses</h2>
          <ol role="list" class="mt-6 grid grid-cols-6 short:mt-4">
            @for (bar of bars(); track bar.month) {
              <li class="min-w-0 text-center text-xs text-neutral-500">
                <div
                  class="flex h-52 flex-col items-center justify-end gap-1 border-b px-1 @2xl:gap-2 short:h-40"
                >
                  <span class="tabular-nums">{{ number.format(bar.count) }}</span>
                  <div
                    aria-hidden="true"
                    class="w-full max-w-24 shrink-0 bg-neutral-900"
                    [style.height.%]="bar.height"
                  ></div>
                </div>
                <span class="mt-2 block" aria-hidden="true">{{ bar.label.slice(0, 3) }}</span>
                <span class="sr-only">{{ bar.label }} de {{ bar.month.slice(0, 4) }}</span>
              </li>
            }
          </ol>
        </section>
      } @else if (failed()) {
        <div class="flex flex-wrap items-center gap-3 text-sm">
          <p role="alert" class="text-danger">No se pudo cargar el panel.</p>
          <button type="button" class="cursor-pointer font-semibold underline" (click)="load()">
            Reintentar
          </button>
        </div>
      } @else {
        <p role="status" class="text-sm text-neutral-500">Cargando datos del panel…</p>
      }
    </div>
  `,
})
export class Panel {
  private readonly http = inject(HttpClient);

  protected readonly today = longDate(new Date());
  protected readonly number = new Intl.NumberFormat('es-AR');
  protected readonly dashboard = signal<Dashboard | null>(null);
  protected readonly failed = signal(false);
  protected readonly bars = computed(() => {
    const months = this.dashboard()?.activeMembersByMonth ?? [];
    const max = Math.max(1, ...months.map(({ count }) => count));
    return months.map((month) => ({
      ...month,
      label: monthName(Number(month.month.slice(5))),
      height: (month.count / max) * 85,
    }));
  });

  constructor() {
    void this.load();
  }

  protected async load(): Promise<void> {
    this.failed.set(false);
    try {
      this.dashboard.set(await firstValueFrom(this.http.get<Dashboard>('/api/dashboard')));
    } catch {
      this.failed.set(true);
    }
  }
}
