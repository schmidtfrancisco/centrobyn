import { NgTemplateOutlet } from '@angular/common';
import { Component, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import {
  LucideBanknote,
  LucideCalendarDays,
  LucideChevronRight,
  LucideCircleCheck,
  LucideDynamicIcon,
  LucideHandCoins,
  LucideLink,
  LucideLoaderCircle,
  LucidePencil,
  LucidePower,
  LucideRotateCcw,
  LucideSearchX,
  LucideSettings2,
  LucideShieldX,
  LucideStickyNote,
  LucideUser,
  LucideUsers,
  type LucideIcon,
} from '@lucide/angular';
import { problemCode } from '../../core/api/api-problem';
import { formatDate } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { formatPerson, personInitials } from '../../shared/format/person';
import { ACTION_CLASSES } from '../../shared/profile/action-tone';
import { ProfileFit } from '../../shared/profile/profile-fit';
import { personalData } from '../../shared/profile/personal-data';
import { UnderConstruction } from '../../shared/under-construction/under-construction';
import { monthLabel } from '../collections/collections-list';
import { CollectionsService, TeacherCollections } from '../collections/collections.service';
import { TeacherCollectionsTab } from '../collections/teacher-collections';
import { TeacherActionDialog } from './teacher-action-dialog';
import { TeacherDialogId, teacherActions } from './teacher-actions';
import { TeacherFormDialog } from './teacher-form-dialog';
import { TeacherStatusDialog } from './teacher-status-dialog';
import { TeacherProfile, TeachersService } from './teachers.service';

type Tab = 'data' | 'groups' | 'salaries' | 'collections' | 'actions';

/**
 * Ficha del profesor (US-26): sus datos y el acceso a todo lo que se puede
 * hacer con él. Desde acá se edita, se desactiva y se reactiva (US-25), y se ve
 * lo cobrado en sus grupos (US-103). El contenido de Grupos y Sueldos, el resto
 * del resumen y las otras acciones son de otras historias: acá tienen su lugar.
 */
@Component({
  selector: 'app-teacher-profile',
  imports: [
    ProfileFit,
    NgTemplateOutlet,
    RouterLink,
    TeacherActionDialog,
    TeacherCollectionsTab,
    TeacherFormDialog,
    TeacherStatusDialog,
    UnderConstruction,
    LucideBanknote,
    LucideCalendarDays,
    LucideChevronRight,
    LucideCircleCheck,
    LucideDynamicIcon,
    LucideHandCoins,
    LucideLink,
    LucideLoaderCircle,
    LucidePencil,
    LucidePower,
    LucideRotateCcw,
    LucideSearchX,
    LucideShieldX,
    LucideStickyNote,
    LucideUser,
    LucideUsers,
  ],
  templateUrl: './teacher-profile.html',
  // El alto mínimo deja lugar al contenido en ventanas bajas: ahí scrollea la página.
  // En pantallas bajas el encabezado está siempre achicado y alcanza con menos.
  host: { class: 'flex min-h-[560px] flex-1 flex-col gap-4 short:min-h-[400px]' },
})
export class TeacherProfilePage {
  private readonly api = inject(TeachersService);
  private readonly collectionsApi = inject(CollectionsService);
  private readonly panel = viewChild<ElementRef<HTMLElement>>('panel');

  protected readonly status = signal<'loading' | 'ready' | 'error' | 'not-found' | 'forbidden'>(
    'loading',
  );
  protected readonly teacher = signal<TeacherProfile | null>(null);
  protected readonly tab = signal<Tab>('data');
  /** El encabezado completo va en Datos y Acciones; en el resto de las solapas, el achicado. */
  protected readonly compact = computed(() => this.tab() !== 'data' && this.tab() !== 'actions');
  protected readonly dialog = signal<TeacherDialogId | null>(null);

  private teacherId = '';
  private lastLoad = 0;

  protected readonly formatDate = formatDate;
  protected readonly formatPerson = formatPerson;
  protected readonly personInitials = personInitials;
  protected readonly actionClasses = ACTION_CLASSES;

  /** Los grupos y el último sueldo son de otras historias. */
  protected readonly pendingSummary: { label: string; icon: LucideIcon }[] = [
    { label: 'Grupos', icon: LucideUsers },
    { label: 'Último sueldo', icon: LucideBanknote },
  ];

  private readonly collections = signal<TeacherCollections | 'loading' | 'error'>('loading');

  /** Lo cobrado en el mes en curso en todos los grupos que da hoy (US-103). */
  protected readonly collected = computed<{ amount: string | null; note: string }>(() => {
    const collections = this.collections();
    if (collections === 'loading') {
      return { amount: null, note: 'Calculando…' };
    }
    if (collections === 'error') {
      return { amount: null, note: 'No pudimos calcularlo' };
    }
    const count = collections.teacherGroups.length;
    const groups =
      count === 0 ? 'sin grupos' : count === 1 ? 'el grupo que da' : `los ${count} grupos que da`;
    return {
      amount: formatMoney(collections.totalAmount),
      note: `${monthLabel(collections.month)} · ${groups}`,
    };
  });

  protected readonly tabs: { id: Tab; label: string; icon: LucideIcon }[] = [
    { id: 'data', label: 'Datos', icon: LucideUser },
    { id: 'groups', label: 'Grupos', icon: LucideUsers },
    { id: 'salaries', label: 'Sueldos', icon: LucideBanknote },
    { id: 'collections', label: 'Cobros por grupo', icon: LucideHandCoins },
    { id: 'actions', label: 'Acciones', icon: LucideSettings2 },
  ];

  protected readonly personalData = computed(() => {
    const person = this.teacher()?.person;
    return person ? personalData(person) : [];
  });

  protected readonly actions = computed(() => {
    const teacher = this.teacher();
    return teacher ? teacherActions(teacher) : [];
  });

  /**
   * A quién se le paga el sueldo. Un tercero inactivo no se precarga: no se
   * ofrece al registrar gastos (US-64).
   */
  protected readonly salaryParams = computed(() => {
    const thirdParty = this.teacher()?.thirdParty;
    return thirdParty?.isActive ? { tercero: thirdParty.id } : {};
  });

  constructor() {
    inject(ActivatedRoute)
      .paramMap.pipe(takeUntilDestroyed())
      .subscribe((params) => {
        this.teacherId = params.get('id') ?? '';
        this.tab.set('data');
        this.dialog.set(null);
        void this.load();
      });
  }

  protected async load(): Promise<void> {
    const load = ++this.lastLoad;
    this.status.set('loading');
    this.teacher.set(null);
    try {
      const teacher = await this.api.profile(this.teacherId);
      if (load === this.lastLoad) {
        this.teacher.set(teacher);
        this.status.set('ready');
        void this.loadCollected(teacher.id);
      }
    } catch (error) {
      if (load === this.lastLoad) {
        this.status.set(this.failure(error));
      }
    }
  }

  private async loadCollected(teacherId: number): Promise<void> {
    const load = this.lastLoad;
    this.collections.set('loading');
    let collections: TeacherCollections | 'error';
    try {
      collections = await this.collectionsApi.ofTeacher(teacherId);
    } catch {
      collections = 'error';
    }
    if (load === this.lastLoad) {
      this.collections.set(collections);
    }
  }

  /** La solapa volvió a pedir lo mismo: el encabezado muestra lo último que llegó. */
  protected updateCollected(collections: TeacherCollections): void {
    this.collections.set(collections);
  }

  private failure(error: unknown): 'error' | 'not-found' | 'forbidden' {
    switch (problemCode(error)) {
      case 'TEACHER_NOT_FOUND':
      // La dirección no tiene un número de ficha válido (`/profesores/abc`).
      case 'VALIDATION_ERROR':
        return 'not-found';
      case 'FORBIDDEN':
        return 'forbidden';
      default:
        return 'error';
    }
  }

  /** La edición, la desactivación o la reactivación devuelven la ficha actualizada. */
  protected updated(teacher: TeacherProfile): void {
    this.teacher.set(teacher);
    this.dialog.set(null);
  }

  protected selectTab(tab: Tab): void {
    this.tab.set(tab);
    const panel = this.panel()?.nativeElement;
    if (panel) {
      panel.scrollTop = 0;
    }
  }
}
