import { NgTemplateOutlet } from '@angular/common';
import { Component, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import {
  LucideArrowLeft,
  LucideBanknote,
  LucideCake,
  LucideCalendarDays,
  LucideChevronRight,
  LucideCircleCheck,
  LucideClipboardList,
  LucideDynamicIcon,
  LucideFilePlus,
  LucideHash,
  LucideHouse,
  LucideIdCard,
  LucideLink,
  LucideLoaderCircle,
  LucideMail,
  LucideMapPin,
  LucidePencil,
  LucidePhone,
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
import { ageOn, formatDate, todayIso } from '../../shared/format/date';
import {
  DOCUMENT_TYPE_LABELS,
  formatDocumentNumber,
  formatMemberNumber,
  formatPerson,
  memberNumberDigits,
  personInitials,
} from '../../shared/format/person';
import { UnderConstruction } from '../../shared/under-construction/under-construction';
import { MemberActionDialog } from './member-action-dialog';
import { MemberAction, MemberDialogId, memberActions } from './member-actions';
import { MemberProfile, MembersService } from './members.service';

type Tab = 'data' | 'guardians' | 'group' | 'activities' | 'billing' | 'actions';

/** Un dato personal; sin `value`, se dice que falta. */
interface PersonalDatum {
  label: string;
  icon: LucideIcon;
  value: string | null;
  note?: string;
  wide?: boolean;
}

/** Cuánto hay que bajar para que el encabezado se achique. */
const COMPACT_FROM_PX = 8;
/** Mientras el encabezado cambia de tamaño, el scroll que eso provoca no cuenta. */
const HEADER_LOCK_MS = 500;

const ACTION_CLASSES: Record<MemberAction['tone'], { card: string; circle: string; hint: string }> =
  {
    primary: {
      card: 'border-neutral-900 bg-neutral-900 text-white hover:border-neutral-700 hover:bg-neutral-700',
      circle: 'bg-white/10 text-white',
      hint: 'text-neutral-300',
    },
    neutral: {
      card: 'border-neutral-300 bg-white text-neutral-900 hover:border-neutral-900 hover:bg-neutral-100',
      circle: 'bg-neutral-100 text-neutral-600',
      hint: 'text-neutral-500',
    },
    success: {
      card: 'border-neutral-300 bg-white text-neutral-900 hover:border-neutral-900 hover:bg-neutral-100',
      circle: 'bg-success-bg text-success',
      hint: 'text-neutral-500',
    },
    danger: {
      card: 'border-danger bg-white text-danger hover:bg-danger-bg',
      circle: 'bg-danger-bg text-danger',
      hint: 'text-danger',
    },
  };

/**
 * Ficha del socio (US-3): sus datos, su grupo familiar y el acceso a todo lo
 * que se puede hacer con él. Es de solo lectura. El contenido de Responsables,
 * Actividades y Cuotas y pagos, el resumen del encabezado y cada acción son de
 * otras historias: acá tienen su lugar.
 */
@Component({
  selector: 'app-member-profile',
  imports: [
    NgTemplateOutlet,
    RouterLink,
    MemberActionDialog,
    UnderConstruction,
    LucideArrowLeft,
    LucideBanknote,
    LucideCalendarDays,
    LucideChevronRight,
    LucideCircleCheck,
    LucideClipboardList,
    LucideDynamicIcon,
    LucideFilePlus,
    LucideHash,
    LucideHouse,
    LucideLink,
    LucideLoaderCircle,
    LucidePencil,
    LucidePower,
    LucideReceipt,
    LucideRotateCcw,
    LucideSearchX,
    LucideShieldX,
    LucideTags,
    LucideTriangleAlert,
    LucideTrophy,
    LucideUsersRound,
  ],
  templateUrl: './member-profile.html',
  // El alto mínimo deja lugar al contenido en ventanas bajas: ahí scrollea la página.
  host: { class: 'flex min-h-[560px] flex-1 flex-col gap-4' },
})
export class MemberProfilePage {
  private readonly api = inject(MembersService);
  private readonly panel = viewChild<ElementRef<HTMLElement>>('panel');

  protected readonly status = signal<'loading' | 'ready' | 'error' | 'not-found' | 'forbidden'>(
    'loading',
  );
  protected readonly member = signal<MemberProfile | null>(null);
  protected readonly tab = signal<Tab>('data');
  /** Encabezado achicado, para dejarle lugar al contenido al bajar. */
  protected readonly compact = signal(false);
  protected readonly dialog = signal<MemberDialogId | null>(null);

  private memberId = '';
  private lastLoad = 0;
  private headerLockedUntil = 0;

  protected readonly formatDate = formatDate;
  protected readonly formatPerson = formatPerson;
  protected readonly formatDocumentNumber = formatDocumentNumber;
  protected readonly formatMemberNumber = formatMemberNumber;
  protected readonly memberNumberDigits = memberNumberDigits;
  protected readonly personInitials = personInitials;
  protected readonly actionClasses = ACTION_CLASSES;

  protected readonly summary: { label: string; icon: LucideIcon }[] = [
    { label: 'Actividades', icon: LucideTrophy },
    { label: 'Cuenta', icon: LucideWallet },
    { label: 'Último pago', icon: LucideReceipt },
  ];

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
    if (!person) {
      return [];
    }
    const { documentNumber, documentType, birthDate } = person;
    const age = birthDate ? ageOn(birthDate, todayIso()) : null;
    return [
      {
        label: documentNumber ? DOCUMENT_TYPE_LABELS[documentType ?? 'DNI'] : 'Documento',
        icon: LucideIdCard,
        value: documentNumber && formatDocumentNumber(documentNumber),
      },
      {
        label: 'Fecha de nacimiento',
        icon: LucideCake,
        value: birthDate && formatDate(birthDate),
        note: age === null ? undefined : `(${age} ${age === 1 ? 'año' : 'años'})`,
      },
      { label: 'Teléfono', icon: LucidePhone, value: person.phone },
      { label: 'Email', icon: LucideMail, value: person.email },
      { label: 'Dirección', icon: LucideMapPin, value: person.address, wide: true },
    ];
  });

  protected readonly actions = computed(() => {
    const member = this.member();
    return member ? memberActions(member) : [];
  });

  constructor() {
    // De la ficha de un socio se pasa a la de otro de su grupo sin salir de la pantalla.
    inject(ActivatedRoute)
      .paramMap.pipe(takeUntilDestroyed())
      .subscribe((params) => {
        this.memberId = params.get('id') ?? '';
        this.tab.set('data');
        this.compact.set(false);
        this.dialog.set(null);
        void this.load();
      });
  }

  protected async load(): Promise<void> {
    const load = ++this.lastLoad;
    this.status.set('loading');
    this.member.set(null);
    try {
      const member = await this.api.profile(this.memberId);
      if (load === this.lastLoad) {
        this.member.set(member);
        this.status.set('ready');
      }
    } catch (error) {
      if (load === this.lastLoad) {
        this.status.set(this.failure(error));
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
    this.compact.set(false);
    this.headerLockedUntil = 0;
    const panel = this.panel()?.nativeElement;
    if (panel) {
      panel.scrollTop = 0;
    }
  }

  protected onScroll(panel: HTMLElement): void {
    this.resizeHeader(panel.scrollTop > (this.compact() ? 0 : COMPACT_FROM_PX));
  }

  /** Con el encabezado chico el contenido puede entrar entero: sin scroll, se vuelve con la rueda. */
  protected onWheel(event: WheelEvent, panel: HTMLElement): void {
    if (event.deltaY < 0 && panel.scrollTop <= 0) {
      this.resizeHeader(false);
    }
  }

  private resizeHeader(compact: boolean): void {
    if (compact !== this.compact() && Date.now() >= this.headerLockedUntil) {
      this.headerLockedUntil = Date.now() + HEADER_LOCK_MS;
      this.compact.set(compact);
    }
  }
}
