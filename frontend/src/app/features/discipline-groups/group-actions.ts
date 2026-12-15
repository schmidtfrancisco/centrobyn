import {
  LucideCalendar,
  LucideCalendarClock,
  LucideCircleDollarSign,
  LucideClipboardList,
  LucideClipboardX,
  LucideGraduationCap,
  LucideLink,
  LucideListTree,
  LucidePencil,
  LucidePower,
  LucideRotateCcw,
  type LucideIcon,
} from '@lucide/angular';
import { ActionTone } from '../../shared/profile/action-tone';
import { DisciplineGroup } from './discipline-groups.service';

/** Título e ícono del modal provisorio de cada acción: cada una es de otra historia. */
export const PENDING_DIALOGS = {
  enroll: { title: 'Inscribir un socio', icon: LucideClipboardList },
  prices: { title: 'Conceptos y precios', icon: LucideCircleDollarSign },
  'assign-teacher': { title: 'Asignar profesor', icon: LucideLink },
  'add-schedule': { title: 'Agregar horario', icon: LucideCalendarClock },
  'billing-months': { title: 'Administrar meses de cobro', icon: LucideCalendar },
  'close-enrollments': { title: 'Cerrar inscripciones en bloque', icon: LucideClipboardX },
  deactivate: { title: 'Desactivar grupo', icon: LucidePower },
  reactivate: { title: 'Reactivar grupo', icon: LucideRotateCcw },
} satisfies Record<string, { title: string; icon: LucideIcon }>;

export type PendingDialogId = keyof typeof PENDING_DIALOGS;

/** Los modales que se abren sobre la ficha. La edición ya existe (US-19). */
export type GroupDialogId = PendingDialogId | 'edit';

/** Una tarjeta de la solapa de acciones. */
export interface GroupAction {
  dialog: GroupDialogId;
  label: string;
  icon: LucideIcon;
  hint: string;
  tone: ActionTone;
}

/** Un grupo está vigente si está activo y su disciplina también. */
export function isCurrent(group: DisciplineGroup): boolean {
  return group.isActive && group.discipline.isActive;
}

/**
 * Las acciones de la solapa, en orden. Inscribir, solo con el grupo vigente.
 * Desactivar o reactivar depende del propio grupo: si lo que está desactivado
 * es la disciplina, reactivar el grupo no cambiaría nada.
 */
export function groupActions(group: DisciplineGroup): GroupAction[] {
  const actions: GroupAction[] = [
    {
      dialog: 'prices',
      label: 'Administrar conceptos y precios',
      icon: LucideCircleDollarSign,
      hint: 'Define el importe de la cuota',
      tone: 'neutral',
    },
    {
      dialog: 'edit',
      label: 'Editar',
      icon: LucidePencil,
      hint: 'Modificar datos del grupo',
      tone: 'neutral',
    },
    {
      dialog: 'assign-teacher',
      label: 'Asignar profesor',
      icon: LucideGraduationCap,
      hint: 'Agregar nuevo profesor al grupo',
      tone: 'neutral',
    },
    {
      // La cuenta es un dato más del grupo: se elige en el formulario de edición.
      dialog: 'edit',
      label: 'Asignar cuenta contable',
      icon: LucideListTree,
      hint: 'Para imputar los cobros',
      tone: 'neutral',
    },
    {
      dialog: 'billing-months',
      label: 'Administrar meses de cobro',
      icon: LucideCalendar,
      hint: 'Definir cuándo se factura',
      tone: 'neutral',
    },
  ];
  if (isCurrent(group)) {
    actions.unshift({
      dialog: 'enroll',
      label: 'Inscribir un socio',
      icon: LucideClipboardList,
      hint: 'Sumarlo a este grupo',
      tone: 'primary',
    });
  }
  if (group.isActive) {
    actions.push(
      {
        dialog: 'close-enrollments',
        label: 'Cerrar inscripciones en bloque',
        icon: LucideClipboardX,
        hint: 'Cierra todas las inscripciones del grupo',
        tone: 'neutral',
      },
      {
        dialog: 'deactivate',
        label: 'Desactivar',
        icon: LucidePower,
        hint: 'Da de baja al grupo',
        tone: 'danger',
      },
    );
  } else {
    actions.push({
      dialog: 'reactivate',
      label: 'Reactivar',
      icon: LucideRotateCcw,
      hint: 'Vuelve a habilitar el grupo',
      tone: 'success',
    });
  }
  return actions;
}
