import {
  LucideBanknote,
  LucideClipboardList,
  LucideFilePlus,
  LucideHistory,
  LucideLink,
  LucidePencil,
  LucideRotateCcw,
  LucideTags,
  LucideUserMinus,
  LucideUserX,
  LucideUsersRound,
  type LucideIcon,
} from '@lucide/angular';
import { ActionTone } from '../../shared/profile/action-tone';
import { MemberProfile } from './members.service';

/** Título e ícono del modal de cada acción sobre el socio. */
export const ACTION_DIALOGS = {
  enroll: { title: 'Inscribir a una actividad', icon: LucideClipboardList },
  edit: { title: 'Editar socio', icon: LucidePencil },
  'change-category': { title: 'Cambiar categoría', icon: LucideTags },
  charge: { title: 'Generar cargo', icon: LucideFilePlus },
  history: { title: 'Historial del socio', icon: LucideHistory },
  'join-group': { title: 'Incorporar a un grupo familiar', icon: LucideUsersRound },
  'leave-group': { title: 'Sacar del grupo familiar', icon: LucideUserMinus },
  'link-guardian': { title: 'Vincular responsable', icon: LucideLink },
  deactivate: { title: 'Dar de baja', icon: LucideUserX },
  reactivate: { title: 'Reactivar socio', icon: LucideRotateCcw },
} satisfies Record<string, { title: string; icon: LucideIcon }>;

/** Las acciones que abren un modal sobre la ficha. */
export type MemberDialogId = keyof typeof ACTION_DIALOGS;

/** Una tarjeta de la solapa de acciones. */
export interface MemberAction {
  /** `pay` no abre un modal: lleva a la pantalla de cobro. */
  id: MemberDialogId | 'pay';
  label: string;
  icon: LucideIcon;
  hint: string;
  tone: ActionTone;
}

/** Las acciones de la solapa, en orden, según el estado del socio y si tiene grupo familiar. */
export function memberActions(member: MemberProfile): MemberAction[] {
  const active = member.status === 'ACTIVE';
  const group = member.familyGroup;
  const actions: MemberAction[] = [
    {
      id: 'pay',
      label: 'Registrar pago',
      icon: LucideBanknote,
      hint: 'Cobranza en mostrador',
      tone: 'primary',
    },
  ];
  if (active) {
    actions.push({
      id: 'enroll',
      label: 'Inscribir a una actividad',
      icon: LucideClipboardList,
      hint: 'Sumarlo a un grupo',
      tone: 'primary',
    });
  }
  actions.push(
    {
      id: 'edit',
      label: 'Editar',
      icon: LucidePencil,
      hint: 'Modificar datos personales',
      tone: 'neutral',
    },
    {
      id: 'change-category',
      label: 'Cambiar categoría',
      icon: LucideTags,
      hint: `Actual: ${member.category.name}`,
      tone: 'neutral',
    },
  );
  if (active) {
    actions.push({
      id: 'charge',
      label: 'Generar cargo',
      icon: LucideFilePlus,
      hint: 'Nuevo cargo para el socio',
      tone: 'neutral',
    });
  }
  actions.push({
    id: 'history',
    label: 'Ver historial',
    icon: LucideHistory,
    hint: 'Cambios registrados',
    tone: 'neutral',
  });
  if (group) {
    // También al dado de baja: la baja no lo saca del grupo.
    actions.push({
      id: 'leave-group',
      label: 'Sacar del grupo familiar',
      icon: LucideUserMinus,
      hint: `En '${group.name}'`,
      tone: 'neutral',
    });
  } else if (active) {
    actions.push({
      id: 'join-group',
      label: 'Incorporar a un grupo familiar',
      icon: LucideUsersRound,
      hint: 'Sumarlo a un grupo existente o crear uno nuevo',
      tone: 'neutral',
    });
  }
  actions.push(
    active
      ? {
          id: 'deactivate',
          label: 'Dar de baja',
          icon: LucideUserX,
          hint: 'Baja definitiva del padrón',
          tone: 'danger',
        }
      : {
          id: 'reactivate',
          label: 'Reactivar',
          icon: LucideRotateCcw,
          hint: 'Vuelve a figurar como socio activo',
          tone: 'success',
        },
  );
  return actions;
}
