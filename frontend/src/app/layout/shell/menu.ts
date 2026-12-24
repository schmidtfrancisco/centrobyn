import {
  LucideArrowDownLeft,
  LucideArrowUpRight,
  LucideBadgeDollarSign,
  LucideBanknote,
  LucideBuilding2,
  LucideCalendarClock,
  LucideCalendarDays,
  LucideCalendarPlus,
  LucideCalendarRange,
  LucideClipboardCheck,
  LucideFileChartColumn,
  LucideFileCheck,
  LucideFileText,
  LucideGraduationCap,
  LucideLandmark,
  LucideLayoutDashboard,
  LucideList,
  LucideListTree,
  LucideMail,
  LucideReceipt,
  LucideRepeat,
  LucideScrollText,
  LucideSettings,
  LucideTags,
  LucideTriangleAlert,
  LucideTrophy,
  LucideUserCheck,
  LucideUserCog,
  LucideUsers,
  LucideUsersRound,
  LucideWallet,
  type LucideIcon,
} from '@lucide/angular';

export interface MenuItem {
  label: string;
  /** Ruta sin la barra inicial; '' es el Panel. */
  path: string;
  icon: LucideIcon;
}

export interface MenuSection {
  /** Sin título: el bloque va arriba de todo, sin encabezado (el Panel). */
  title?: string;
  items: MenuItem[];
}

/** Menú lateral definitivo de la aplicación. */
export const MENU: MenuSection[] = [
  {
    items: [{ label: 'Panel', path: '', icon: LucideLayoutDashboard }],
  },
  {
    title: 'Socios',
    items: [
      { label: 'Socios', path: 'socios', icon: LucideList },
      { label: 'Grupos familiares', path: 'grupos-familiares', icon: LucideUsersRound },
      { label: 'Categorías', path: 'categorias', icon: LucideTags },
    ],
  },
  {
    title: 'Actividades',
    items: [
      { label: 'Disciplinas', path: 'disciplinas', icon: LucideTrophy },
      { label: 'Grupos', path: 'grupos', icon: LucideUsers },
      { label: 'Profesores', path: 'profesores', icon: LucideGraduationCap },
      { label: 'Grilla semanal', path: 'grilla-semanal', icon: LucideCalendarClock },
    ],
  },
  {
    title: 'Cuotas',
    items: [
      { label: 'Facturación del mes', path: 'facturacion', icon: LucideCalendarPlus },
      { label: 'Cargos', path: 'cargos', icon: LucideFileText },
      { label: 'Conceptos y precios', path: 'conceptos', icon: LucideBadgeDollarSign },
      { label: 'Períodos', path: 'periodos', icon: LucideCalendarDays },
    ],
  },
  {
    title: 'Cobranza',
    items: [
      { label: 'Registrar cobro', path: 'cobros/nuevo', icon: LucideBanknote },
      { label: 'Cobros', path: 'cobros', icon: LucideReceipt },
      { label: 'Morosos', path: 'morosos', icon: LucideTriangleAlert },
      { label: 'Cobradores', path: 'cobradores', icon: LucideUserCheck },
      { label: 'Seguimiento', path: 'seguimiento-de-cobradores', icon: LucideClipboardCheck },
      { label: 'Débito automático', path: 'debito-automatico', icon: LucideRepeat },
      { label: 'Envíos de recibos', path: 'envios-de-recibos', icon: LucideMail },
    ],
  },
  {
    title: 'Tesorería',
    items: [
      { label: 'Registrar pago', path: 'movimientos/nuevo-gasto', icon: LucideArrowUpRight },
      { label: 'Registrar ingreso', path: 'movimientos/nuevo-ingreso', icon: LucideArrowDownLeft },
      { label: 'Movimientos', path: 'movimientos', icon: LucideScrollText },
      { label: 'Cheques', path: 'cheques', icon: LucideFileCheck },
      { label: 'Cuentas financieras', path: 'cuentas-financieras', icon: LucideLandmark },
      { label: 'Terceros', path: 'terceros', icon: LucideBuilding2 },
      { label: 'Medios de pago', path: 'medios-de-pago', icon: LucideWallet },
    ],
  },
  {
    title: 'Contabilidad',
    items: [
      { label: 'Plan de cuentas', path: 'plan-de-cuentas', icon: LucideListTree },
      { label: 'Meses contables', path: 'meses-contables', icon: LucideCalendarRange },
    ],
  },
  {
    title: 'Reportes',
    items: [
      { label: 'Ingresos y egresos', path: 'ingresos-y-egresos', icon: LucideFileChartColumn },
      { label: 'Ingresos detallados', path: 'ingresos-detallados', icon: LucideFileChartColumn },
      { label: 'Resumen de cuentas', path: 'resumen-de-cuentas', icon: LucideFileChartColumn },
    ],
  },
  {
    title: 'Administración',
    items: [
      { label: 'Usuarios', path: 'usuarios', icon: LucideUserCog },
      { label: 'Configuración del club', path: 'configuracion', icon: LucideSettings },
    ],
  },
];

/**
 * Pantallas que no son una opción del menú, con su miga de pan. Mientras se
 * está en una, queda marcada la opción del menú de la que cuelga su ruta.
 */
/**
 * Pantallas que no están en el menú. Las que tienen `back` muestran, debajo de
 * la miga de pan, el enlace para volver al listado del que se llega.
 */
export const SUBPAGES: {
  pattern: RegExp;
  breadcrumb: string;
  back?: { path: string; label: string };
}[] = [
  { pattern: /^socios\/nuevo$/, breadcrumb: 'Socios / Nuevo socio' },
  {
    pattern: /^socios\/\d+$/,
    breadcrumb: 'Socios / Ficha del socio',
    back: { path: '/socios', label: 'Volver al padrón' },
  },
  {
    pattern: /^grupos\/\d+$/,
    breadcrumb: 'Grupos / Ficha del grupo',
    back: { path: '/grupos', label: 'Volver al listado de grupos' },
  },
  { pattern: /^profesores\/nuevo$/, breadcrumb: 'Profesores / Nuevo profesor' },
  {
    pattern: /^profesores\/\d+$/,
    breadcrumb: 'Profesores / Ficha del profesor',
    back: { path: '/profesores', label: 'Volver a profesores' },
  },
  { pattern: /^cargos\/emitir$/, breadcrumb: 'Cargos / Emitir cargos' },
  { pattern: /^cobradores\/cartera$/, breadcrumb: 'Cobradores / Armar cartera' },
];
