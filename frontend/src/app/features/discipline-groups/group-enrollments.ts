import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  LucideCircleMinus,
  LucideClipboardList,
  LucideClipboardX,
  LucideEye,
  LucideLoaderCircle,
  LucideRotateCcw,
} from '@lucide/angular';
import { formatDate } from '../../shared/format/date';
import { formatPerson, memberNumberDigits } from '../../shared/format/person';
import { EnrollmentEndDialog } from '../enrollments/enrollment-end-dialog';
import {
  DisciplineGroup,
  DisciplineGroupsService,
  GroupEnrollment,
} from './discipline-groups.service';
import { isCurrent } from './group-actions';
import { ScheduledEnrollmentEndBadge } from './scheduled-enrollment-end-badge';

/**
 * Solapa Inscripciones de la ficha del grupo (US-32): los inscriptos vigentes
 * y, a pedido, también las inscripciones cerradas, después y marcadas. Inscribir
 * va en el encabezado, solo con el grupo vigente; dar de baja, en el menú de
 * cada inscripción activa. Toda la fila lleva a la ficha del socio.
 */
@Component({
  selector: 'app-group-enrollments',
  imports: [
    RouterLink,
    EnrollmentEndDialog,
    ScheduledEnrollmentEndBadge,
    LucideCircleMinus,
    LucideClipboardList,
    LucideClipboardX,
    LucideEye,
    LucideLoaderCircle,
    LucideRotateCcw,
  ],
  host: {
    class: 'flex flex-none flex-col gap-3',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'closeMenu()',
  },
  template: `
    @let focusRing =
      'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900';
    @let grid = 'grid grid-cols-[minmax(0,1fr)_100px_300px_140px] items-center gap-x-4 px-3';
    <div class="flex min-h-10 items-center justify-between gap-4">
      <div class="flex flex-col gap-1">
        <h2 class="subsection-title flex items-center gap-2">
          <svg lucideClipboardList [size]="16" aria-hidden="true"></svg>
          Inscripciones
        </h2>
        <p class="text-sm text-neutral-500" aria-live="polite">{{ total() }}</p>
      </div>
      <div class="flex items-center gap-6">
        <label class="flex cursor-pointer items-center gap-3 text-sm whitespace-nowrap">
          Ver inscripciones cerradas
          <button
            type="button"
            role="switch"
            [attr.aria-checked]="showClosed()"
            aria-label="Ver inscripciones cerradas"
            [class]="
              'relative h-5 w-9 flex-none cursor-pointer rounded-full ' +
              focusRing +
              (showClosed() ? ' bg-neutral-900' : ' bg-neutral-300')
            "
            (click)="toggleClosed()"
          >
            <span
              class="absolute top-0.5 size-4 rounded-full bg-white transition-[left] duration-100"
              [class]="showClosed() ? 'left-[18px]' : 'left-0.5'"
            ></span>
          </button>
        </label>
        @if (canEnroll()) {
          <button
            type="button"
            [class]="
              'inline-flex h-10 flex-none cursor-pointer items-center justify-center gap-2 rounded-md bg-neutral-900 px-4 text-sm font-semibold whitespace-nowrap text-white hover:bg-neutral-700 ' +
              focusRing
            "
            (click)="enroll.emit()"
          >
            <svg lucideClipboardList [size]="16" aria-hidden="true"></svg>
            Inscribir socio
          </button>
        }
      </div>
    </div>

    @switch (status()) {
      @case ('loading') {
        <div
          role="status"
          class="flex items-center justify-center gap-2 py-16 text-sm text-neutral-500"
        >
          <svg lucideLoaderCircle [size]="16" aria-hidden="true" class="animate-spin"></svg>
          Cargando los inscriptos…
        </div>
      }
      @case ('error') {
        <div role="alert" class="flex flex-col items-center gap-3 py-16 text-center">
          <p class="text-sm text-neutral-500">No pudimos cargar los inscriptos del grupo.</p>
          <button
            type="button"
            [class]="
              'inline-flex h-10 cursor-pointer items-center gap-2 rounded-md border border-neutral-300 bg-white px-4 text-sm font-semibold hover:border-neutral-900 hover:bg-neutral-100 ' +
              focusRing
            "
            (click)="load()"
          >
            <svg lucideRotateCcw [size]="16" aria-hidden="true"></svg>
            Reintentar
          </button>
        </div>
      }
      @case ('ready') {
        @if (rows().length === 0) {
          <div
            class="flex flex-col items-center justify-center gap-2 rounded-lg border bg-white px-6 py-12 text-center"
          >
            <span
              class="mb-1 flex size-9 items-center justify-center rounded-full bg-neutral-100 text-neutral-600"
            >
              <svg lucideClipboardList [size]="16" aria-hidden="true"></svg>
            </span>
            <div class="text-base font-semibold">{{ empty().title }}</div>
            <p class="text-sm text-neutral-500">{{ empty().hint }}</p>
          </div>
        } @else {
          <!-- Sin recortar lo que sobresale: el menú de la fila se abre por encima de la tabla. -->
          <div role="table" aria-label="Inscriptos" class="rounded-lg border bg-white">
            <div
              role="row"
              [class]="'table-header h-10 rounded-t-[7px] border-b bg-neutral-100 ' + grid"
            >
              <div role="columnheader">Socio</div>
              <div role="columnheader">N° socio</div>
              <div role="columnheader">Inscripción</div>
              <div role="columnheader"><span class="sr-only">Acciones</span></div>
            </div>
            @for (enrollment of rows(); track enrollment.id; let first = $first; let last = $last) {
              @let name = formatPerson(enrollment.member);
              @let menuOpen = openMenuId() === enrollment.id;
              <!-- «Ver ficha» cubre toda la fila; el menú va por encima. -->
              <div
                role="row"
                [class]="
                  'group relative h-11 text-sm hover:bg-neutral-100 ' +
                  grid +
                  (last ? ' rounded-b-[7px]' : ' border-b border-neutral-100') +
                  (enrollment.isActive ? '' : ' text-neutral-500')
                "
              >
                <div role="cell" class="truncate font-semibold" [title]="name">{{ name }}</div>
                <div role="cell">{{ memberNumberDigits(enrollment.member.memberNumber) }}</div>
                <div role="cell" class="flex items-center gap-2 whitespace-nowrap">
                  {{ period(enrollment) }}
                  @if (!enrollment.isActive) {
                    <span
                      class="inline-flex items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold text-neutral-600"
                    >
                      <svg lucideCircleMinus [size]="14" aria-hidden="true"></svg>
                      Cerrada
                    </span>
                  } @else if (enrollment.endedOn; as endedOn) {
                    <app-scheduled-enrollment-end-badge [endedOn]="endedOn" />
                  }
                </div>
                <div role="cell" class="flex items-center justify-end gap-3">
                  <a
                    [routerLink]="['/socios', enrollment.member.id]"
                    [attr.aria-label]="'Ver ficha de ' + name"
                    class="inline-flex items-center gap-1.5 font-semibold whitespace-nowrap text-neutral-900 outline-none group-hover:underline after:absolute after:inset-0 focus-visible:after:outline-2 focus-visible:after:-outline-offset-2 focus-visible:after:outline-neutral-900"
                  >
                    <svg lucideEye [size]="16" aria-hidden="true"></svg>
                    Ver ficha
                  </a>
                  @if (enrollment.isActive) {
                    <div class="relative" [class]="menuOpen ? 'z-20' : 'z-10'" data-row-menu>
                      <button
                        type="button"
                        aria-haspopup="menu"
                        [attr.aria-expanded]="menuOpen"
                        [attr.aria-label]="'Acciones de ' + name"
                        [class]="
                          'flex size-7 cursor-pointer items-center justify-center rounded-md border text-sm font-semibold hover:border-neutral-200 hover:bg-neutral-100 hover:text-neutral-900 ' +
                          focusRing +
                          (menuOpen
                            ? ' border-neutral-200 bg-neutral-100 text-neutral-900'
                            : ' border-transparent text-neutral-500')
                        "
                        (click)="toggleMenu(enrollment.id)"
                      >
                        ···
                      </button>
                      @if (menuOpen) {
                        <!-- En la última fila se abre hacia arriba, para no quedar fuera de la vista. -->
                        <div
                          role="menu"
                          [attr.aria-label]="'Acciones de ' + name"
                          class="absolute right-0 flex w-max min-w-[200px] flex-col rounded-lg border bg-white p-1"
                          [class]="
                            last && !first ? 'bottom-[calc(100%+4px)]' : 'top-[calc(100%+4px)]'
                          "
                        >
                          <button
                            type="button"
                            role="menuitem"
                            class="flex w-full cursor-pointer items-center gap-2 rounded-md px-3 py-2 text-left text-sm whitespace-nowrap text-danger hover:bg-danger-bg focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900"
                            (click)="openEnd(enrollment)"
                          >
                            <svg
                              lucideClipboardX
                              [size]="16"
                              aria-hidden="true"
                              class="flex-none"
                            ></svg>
                            Cerrar inscripción
                          </button>
                        </div>
                      }
                    </div>
                  } @else {
                    <span class="size-7 flex-none"></span>
                  }
                </div>
              </div>
            }
          </div>
        }
      }
    }

    @if (endDialog(); as data) {
      <app-enrollment-end-dialog
        [member]="data.member"
        [enrollment]="data.enrollment"
        (changed)="load()"
        (closed)="ending.set(null)"
      />
    }
  `,
})
export class GroupEnrollments implements OnInit {
  private readonly api = inject(DisciplineGroupsService);

  readonly group = input.required<DisciplineGroup>();
  /** Inscribir es de US-29: la ficha abre su modal con el grupo cargado. */
  readonly enroll = output<void>();
  /** Cuántos inscriptos vigentes hay, cada vez que llegan: la ficha lo muestra en la ocupación. */
  readonly activeCount = output<number>();

  protected readonly formatPerson = formatPerson;
  protected readonly memberNumberDigits = memberNumberDigits;

  protected readonly status = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly showClosed = signal(false);
  protected readonly openMenuId = signal<number | null>(null);
  /** La inscripción que se está dando de baja. */
  protected readonly ending = signal<GroupEnrollment | null>(null);
  private readonly enrollments = signal<GroupEnrollment[]>([]);
  /** Si lo último que llegó incluye las cerradas: recién ahí se sabe si el grupo nunca tuvo a nadie. */
  private readonly closedLoaded = signal(false);

  protected readonly canEnroll = computed(() => isCurrent(this.group()));

  /** El backend ya las manda en orden: vigentes y cerradas, por apellido y nombre. */
  protected readonly rows = computed(() =>
    this.showClosed() ? this.enrollments() : this.enrollments().filter((e) => e.isActive),
  );

  /** El mismo número que la ocupación de la ficha. */
  protected readonly total = computed(() => {
    const active = this.group().activeEnrollments;
    return `${active} ${active === 1 ? 'inscripción activa' : 'inscripciones activas'}`;
  });

  protected readonly empty = computed(() => {
    const never = this.showClosed() && this.closedLoaded();
    return {
      title: never
        ? 'Este grupo todavía no tiene inscripciones'
        : 'Este grupo no tiene inscriptos activos',
      hint: this.canEnroll()
        ? `Inscribí ${never ? 'al primer' : 'a un'} socio con el botón de arriba.`
        : 'El grupo está inactivo: no se puede inscribir a nadie.',
    };
  });

  /** Lo que necesita el modal de la baja (US-30). */
  protected readonly endDialog = computed(() => {
    const enrollment = this.ending();
    if (!enrollment) {
      return null;
    }
    const { id, enrolledOn, endedOn, member } = enrollment;
    return {
      member: { memberNumber: member.memberNumber, person: member },
      enrollment: { id, enrolledOn, endedOn, group: this.group() },
    };
  });

  /** Solo vale la última carga. */
  private lastLoad = 0;

  ngOnInit(): void {
    void this.load();
  }

  /** También después de una baja y, desde la ficha, después de inscribir a alguien. */
  async load(): Promise<void> {
    const load = ++this.lastLoad;
    const includeClosed = this.showClosed();
    // Al mostrar u ocultar las cerradas, lo que ya se ve queda hasta que llega lo nuevo.
    if (this.status() !== 'ready') {
      this.status.set('loading');
    }
    try {
      const enrollments = await this.api.listEnrollments(this.group().id, includeClosed);
      if (load === this.lastLoad) {
        this.enrollments.set(enrollments);
        this.closedLoaded.set(includeClosed);
        this.status.set('ready');
        this.activeCount.emit(enrollments.filter((e) => e.isActive).length);
      }
    } catch {
      if (load === this.lastLoad) {
        this.enrollments.set([]);
        this.status.set('error');
      }
    }
  }

  protected toggleClosed(): void {
    this.showClosed.update((show) => !show);
    this.closeMenu();
    void this.load();
  }

  /** Vigente: desde cuándo. Cerrada: desde y hasta. */
  protected period(enrollment: GroupEnrollment): string {
    const from = formatDate(enrollment.enrolledOn);
    return enrollment.isActive || !enrollment.endedOn
      ? from
      : `${from} – ${formatDate(enrollment.endedOn)}`;
  }

  // ---- Menú de cada inscripción ------------------------------------------

  protected toggleMenu(id: number): void {
    this.openMenuId.update((open) => (open === id ? null : id));
  }

  protected closeMenu(): void {
    this.openMenuId.set(null);
  }

  /** Un clic fuera de los menús cierra el abierto. */
  protected onDocumentClick(event: MouseEvent): void {
    const target = event.target as Element | null;
    if (this.openMenuId() !== null && !target?.closest('[data-row-menu]')) {
      this.closeMenu();
    }
  }

  protected openEnd(enrollment: GroupEnrollment): void {
    this.closeMenu();
    this.ending.set(enrollment);
  }
}
