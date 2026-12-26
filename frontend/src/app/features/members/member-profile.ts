import { NgTemplateOutlet } from '@angular/common';
import { Component, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import {
  LucideBanknote,
  LucideCalendarDays,
  LucideChevronRight,
  LucideCircleCheck,
  LucideDynamicIcon,
  LucideHash,
  LucideHouse,
  LucideLoaderCircle,
  LucidePencil,
  LucidePower,
  LucideReceipt,
  LucideRotateCcw,
  LucideSearchX,
  LucideSettings2,
  LucideShieldX,
  LucideTags,
  LucideTriangleAlert,
  LucideTrophy,
  LucideUser,
  LucideUsers,
  LucideUsersRound,
  LucideWallet,
  type LucideIcon,
} from '@lucide/angular';
import { problemCode } from '../../core/api/api-problem';
import { formatDate } from '../../shared/format/date';
import {
  formatDocumentNumber,
  formatMemberNumber,
  formatPerson,
  memberNumberDigits,
  personInitials,
} from '../../shared/format/person';
import { ACTION_CLASSES } from '../../shared/profile/action-tone';
import { ProfileFit } from '../../shared/profile/profile-fit';
import { PersonalDatum, personalData } from '../../shared/profile/personal-data';
import { EnrollmentFormDialog } from '../enrollments/enrollment-form-dialog';
import { MemberActionDialog } from './member-action-dialog';
import { MemberActivities } from './member-activities';
import { daysLabel, MEMBER_ACCOUNT_STYLES, MemberCharges } from './member-charges';
import { MemberGuardians } from './member-guardians';
import { MemberDialogId, memberActions } from './member-actions';
import { MemberEnrollmentsService } from './member-enrollments.service';
import { MemberAccountStatus, MemberProfile, MembersService } from './members.service';

type SummaryTone = 'value' | 'empty' | 'pending';

type Tab = 'data' | 'guardians' | 'group' | 'activities' | 'billing' | 'actions';

/**
 * Ficha del socio (US-3): sus datos, su grupo familiar y el acceso a todo lo
 * que se puede hacer con él. Es de solo lectura. Los responsables se
 * administran en su solapa (US-9), las actividades se ven en la suya (US-31),
 * que también da la tarjeta de actividades del resumen, y los cargos en Cuotas y
 * pagos (US-47). El resto del resumen y cada acción son de otras historias: acá
 * tienen su lugar.
 */
@Component({
  selector: 'app-member-profile',
  imports: [
    ProfileFit,
    NgTemplateOutlet,
    RouterLink,
    EnrollmentFormDialog,
    MemberActionDialog,
    MemberActivities,
    MemberCharges,
    MemberGuardians,
    LucideBanknote,
    LucideCalendarDays,
    LucideChevronRight,
    LucideCircleCheck,
    LucideDynamicIcon,
    LucideHash,
    LucideHouse,
    LucideLoaderCircle,
    LucidePencil,
    LucidePower,
    LucideRotateCcw,
    LucideSearchX,
    LucideShieldX,
    LucideTags,
    LucideTriangleAlert,
    LucideUser,
    LucideUsersRound,
  ],
  templateUrl: './member-profile.html',
  // El alto mínimo deja lugar al contenido en ventanas bajas: ahí scrollea la página.
  // En pantallas bajas el encabezado está siempre achicado y alcanza con menos.
  host: { class: 'flex min-h-[560px] flex-1 flex-col gap-4 short:min-h-[400px]' },
})
export class MemberProfilePage {
  private readonly api = inject(MembersService);
  private readonly enrollmentsApi = inject(MemberEnrollmentsService);
  private readonly router = inject(Router);
  private readonly panel = viewChild<ElementRef<HTMLElement>>('panel');
  private readonly activities = viewChild(MemberActivities);

  protected readonly status = signal<'loading' | 'ready' | 'error' | 'not-found' | 'forbidden'>(
    'loading',
  );
  protected readonly member = signal<MemberProfile | null>(null);
  protected readonly account = signal<MemberAccountStatus | 'loading' | 'error'>('loading');
  protected readonly tab = signal<Tab>('data');
  /** El encabezado completo va en Datos y Acciones; en el resto de las solapas, el achicado. */
  protected readonly compact = computed(() => this.tab() !== 'data' && this.tab() !== 'actions');
  protected readonly dialog = signal<MemberDialogId | null>(null);
  /** Inscripciones vigentes del socio, para el resumen del encabezado. */
  protected readonly activeEnrollments = signal<number | 'loading' | 'error'>('loading');

  private memberId = '';
  private lastLoad = 0;
  private lastAccountRefresh = 0;

  protected readonly formatDate = formatDate;
  protected readonly formatPerson = formatPerson;
  protected readonly formatDocumentNumber = formatDocumentNumber;
  protected readonly formatMemberNumber = formatMemberNumber;
  protected readonly memberNumberDigits = memberNumberDigits;
  protected readonly personInitials = personInitials;
  protected readonly actionClasses = ACTION_CLASSES;

  /** `value`: un dato; `empty`: no hay nada que mostrar; `pending`: no se puede mostrar. */
  protected readonly summary = computed(() => {
    const cards: {
      label: string;
      icon: LucideIcon;
      text: string;
      tone: SummaryTone;
      color?: string;
    }[] = [
      { label: 'Actividades', icon: LucideTrophy, ...this.activitiesSummary() },
      { label: 'Cuenta', icon: LucideWallet, ...this.accountSummary() },
      { label: 'Último pago', icon: LucideReceipt, text: 'Todavía no disponible', tone: 'pending' },
    ];
    return cards;
  });

  private accountSummary(): { text: string; tone: SummaryTone; color?: string } {
    const account = this.account();
    if (account === 'loading') {
      return { text: 'Cargando…', tone: 'pending' };
    }
    if (account === 'error') {
      return { text: 'No se pudo cargar', tone: 'pending' };
    }
    const { label, text: color } = MEMBER_ACCOUNT_STYLES[account.status];
    return {
      text: account.daysOverdue ? `${label} · ${daysLabel(account.daysOverdue)}` : label,
      tone: 'value',
      color,
    };
  }

  private activitiesSummary(): { text: string; tone: SummaryTone } {
    const count = this.activeEnrollments();
    switch (count) {
      case 'loading':
        return { text: 'Cargando…', tone: 'pending' };
      case 'error':
        return { text: 'No se pudo cargar', tone: 'pending' };
      case 0:
        return { text: 'Sin inscripciones activas', tone: 'empty' };
      case 1:
        return { text: '1 inscripción activa', tone: 'value' };
      default:
        return { text: `${count} inscripciones activas`, tone: 'value' };
    }
  }

  protected readonly tabs = computed(() => {
    const member = this.member();
    const tabs: { id: Tab; label: string; icon: LucideIcon; visible: boolean }[] = [
      { id: 'data', label: 'Datos personales', icon: LucideUser, visible: true },
      {
        id: 'guardians',
        label: 'Responsables',
        icon: LucideUsers,
        visible: member?.isMinor === true,
      },
      { id: 'group', label: 'Grupo familiar', icon: LucideHouse, visible: !!member?.familyGroup },
      { id: 'activities', label: 'Actividades', icon: LucideTrophy, visible: true },
      { id: 'billing', label: 'Cuotas y pagos', icon: LucideReceipt, visible: true },
      { id: 'actions', label: 'Acciones', icon: LucideSettings2, visible: true },
    ];
    return tabs.filter((tab) => tab.visible);
  });

  protected readonly personalData = computed<PersonalDatum[]>(() => {
    const person = this.member()?.person;
    return person ? personalData(person) : [];
  });

  protected readonly actions = computed(() => {
    const member = this.member();
    return member ? memberActions(member) : [];
  });

  constructor() {
    // De la ficha de un socio se pasa a la de otro de su grupo sin salir de la pantalla.
    const route = inject(ActivatedRoute);
    route.paramMap.pipe(takeUntilDestroyed())
      .subscribe((params) => {
        this.memberId = params.get('id') ?? '';
        this.tab.set(route.snapshot.queryParamMap.get('solapa') === 'acciones' ? 'actions' : 'data');
        this.dialog.set(null);
        void this.load();
      });
  }

  protected async load(): Promise<void> {
    const load = ++this.lastLoad;
    this.status.set('loading');
    this.member.set(null);
    this.account.set('loading');
    this.activeEnrollments.set('loading');
    try {
      const member = await this.api.profile(this.memberId);
      if (load === this.lastLoad) {
        this.member.set(member);
        this.status.set('ready');
        void this.loadActiveEnrollments(load, member.id);
        void this.refreshAccount(member.id);
      }
    } catch (error) {
      if (load === this.lastLoad) {
        this.status.set(this.failure(error));
      }
    }
  }

  private async loadActiveEnrollments(load: number, memberId: number): Promise<void> {
    try {
      const enrollments = await this.enrollmentsApi.list(memberId, false);
      if (load === this.lastLoad) {
        this.activeEnrollments.set(enrollments.length);
      }
    } catch {
      if (load === this.lastLoad) {
        this.activeEnrollments.set('error');
      }
    }
  }

  /** Se lo inscribió (US-29): cambian el resumen y, si está a la vista, la solapa de actividades. */
  protected enrolled(memberId: number): void {
    void this.activities()?.load();
    void this.loadActiveEnrollments(this.lastLoad, memberId);
  }

  /** Emitir cargos (US-48) tiene pantalla propia, con el socio ya elegido. */
  protected issueCharges(memberId: number): void {
    void this.router.navigate(['/cargos/emitir'], { queryParams: { socio: memberId } });
  }

  protected async refreshAccount(memberId: number): Promise<void> {
    const load = this.lastLoad;
    const refresh = ++this.lastAccountRefresh;
    this.account.set('loading');
    try {
      const account = await this.api.accountStatus(memberId);
      if (load === this.lastLoad && refresh === this.lastAccountRefresh) {
        this.account.set(account);
      }
    } catch {
      if (load === this.lastLoad && refresh === this.lastAccountRefresh) {
        this.account.set('error');
      }
    }
  }

  private failure(error: unknown): 'error' | 'not-found' | 'forbidden' {
    switch (problemCode(error)) {
      case 'MEMBER_NOT_FOUND':
      // La dirección no tiene un número de ficha válido (`/socios/abc`).
      case 'VALIDATION_ERROR':
        return 'not-found';
      case 'FORBIDDEN':
        return 'forbidden';
      default:
        return 'error';
    }
  }

  protected selectTab(tab: Tab): void {
    this.tab.set(tab);
    const panel = this.panel()?.nativeElement;
    if (panel) {
      panel.scrollTop = 0;
    }
  }
}
