import {
  LucideBanknote,
  LucideDownload,
  LucideLink,
  LucidePencil,
  LucidePower,
  LucideRotateCcw,
  LucideUsers,
  type LucideIcon,
} from '@lucide/angular';
import { ActionTone } from '../../shared/profile/action-tone';
import { TeacherProfile } from './teachers.service';

/** Título e ícono del modal de cada acción sobre el profesor. */
export const ACTION_DIALOGS = {
  'assign-group': { title: 'Asignar a un grupo', icon: LucideLink },
  edit: { title: 'Editar profesor', icon: LucidePencil },
  'export-collections': { title: 'Exportar cobros por grupo', icon: LucideDownload },
  deactivate: { title: 'Desactivar profesor', icon: LucidePower },
  reactivate: { title: 'Reactivar profesor', icon: LucideRotateCcw },
} satisfies Record<string, { title: string; icon: LucideIcon }>;

/** Las acciones que abren un modal sobre la ficha. */
export type TeacherDialogId = keyof typeof ACTION_DIALOGS;

/** Una tarjeta de la solapa de acciones. */
export interface TeacherAction {
  /** `pay-salary` no abre un modal: lleva al registro de gastos. */
  id: TeacherDialogId | 'pay-salary';
  label: string;
  icon: LucideIcon;
  hint: string;
  tone: ActionTone;
}

/** Las acciones de la solapa, en orden, según el estado del profesor. */
export function teacherActions(teacher: TeacherProfile): TeacherAction[] {
  const paySalary: TeacherAction = {
    id: 'pay-salary',
    label: 'Registrar pago de sueldo',
    icon: LucideBanknote,
    hint: 'Sueldo mensual del profesor',
    tone: 'primary',
  };
  const edit: TeacherAction = {
    id: 'edit',
    label: 'Editar',
    icon: LucidePencil,
    hint: 'Modificar datos del profesor',
    tone: 'neutral',
  };
  if (!teacher.isActive) {
    return [
      paySalary,
      edit,
      {
        id: 'reactivate',
        label: 'Reactivar',
        icon: LucideRotateCcw,
        hint: 'Vuelve a ofrecerse al armar grupos',
        tone: 'neutral',
      },
    ];
  }
  return [
    paySalary,
    {
      id: 'assign-group',
      label: 'Asignar a un grupo',
      icon: LucideUsers,
      hint: 'Sumarlo como titular o ayudante',
      tone: 'primary',
    },
    edit,
    {
      id: 'deactivate',
      label: 'Desactivar',
      icon: LucidePower,
      hint: 'Deja de ofrecerse al armar grupos',
      tone: 'danger',
    },
  ];
}
