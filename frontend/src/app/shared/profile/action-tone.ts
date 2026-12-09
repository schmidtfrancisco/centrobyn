/** Aspecto de una tarjeta de la solapa de acciones de una ficha. */
export type ActionTone = 'primary' | 'neutral' | 'success' | 'danger';

export const ACTION_CLASSES: Record<ActionTone, { card: string; circle: string; hint: string }> = {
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
