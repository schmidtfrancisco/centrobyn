import { Routes } from '@angular/router';
import { authGuard, guestGuard } from './core/auth/auth.guards';
import { MENU } from './layout/shell/menu';

const APP_NAME = 'Centro Blanco y Negro';

/** Opciones del menú que ya tienen pantalla propia. */
const featureRoutes: Routes = [
  {
    path: 'socios',
    title: `Socios · ${APP_NAME}`,
    loadComponent: () => import('./features/members/members').then((m) => m.Members),
  },
  {
    path: 'socios/nuevo',
    title: `Nuevo socio · ${APP_NAME}`,
    loadComponent: () => import('./features/members/new-member').then((m) => m.NewMember),
  },
  {
    path: 'socios/:id',
    title: `Ficha del socio · ${APP_NAME}`,
    loadComponent: () =>
      import('./features/members/member-profile').then((m) => m.MemberProfilePage),
  },
  {
    path: 'categorias',
    title: `Categorías · ${APP_NAME}`,
    loadComponent: () =>
      import('./features/member-categories/member-categories').then((m) => m.MemberCategories),
  },
  {
    path: 'disciplinas',
    title: `Disciplinas · ${APP_NAME}`,
    loadComponent: () => import('./features/disciplines/disciplines').then((m) => m.Disciplines),
  },
  {
    path: 'grupos',
    title: `Grupos · ${APP_NAME}`,
    loadComponent: () =>
      import('./features/discipline-groups/discipline-groups').then((m) => m.DisciplineGroups),
  },
  {
    path: 'grupos/:id',
    title: `Ficha del grupo · ${APP_NAME}`,
    loadComponent: () =>
      import('./features/discipline-groups/group-profile').then((m) => m.GroupProfilePage),
  },
  {
    path: 'profesores',
    title: `Profesores · ${APP_NAME}`,
    loadComponent: () => import('./features/teachers/teachers').then((m) => m.Teachers),
  },
  {
    path: 'profesores/:id',
    title: `Ficha del profesor · ${APP_NAME}`,
    loadComponent: () =>
      import('./features/teachers/teacher-profile').then((m) => m.TeacherProfilePage),
  },
  {
    path: 'movimientos/nuevo-gasto',
    title: `Registrar pago · ${APP_NAME}`,
    data: { direction: 'EXPENSE' },
    loadComponent: () =>
      import('./features/cash-transactions/cash-transaction-register').then(
        (m) => m.CashTransactionRegister,
      ),
  },
  {
    path: 'movimientos/nuevo-ingreso',
    title: `Registrar ingreso · ${APP_NAME}`,
    data: { direction: 'INCOME' },
    loadComponent: () =>
      import('./features/cash-transactions/cash-transaction-register').then(
        (m) => m.CashTransactionRegister,
      ),
  },
  {
    path: 'facturacion',
    title: `Facturación del mes · ${APP_NAME}`,
    loadComponent: () =>
      import('./features/billing-periods/billing-generation').then((m) => m.BillingGeneration),
  },
  {
    path: 'cargos',
    title: `Cargos · ${APP_NAME}`,
    loadComponent: () => import('./features/charges/charges').then((m) => m.Charges),
  },
  {
    // Con `?socio=` (desde la ficha) el socio viene elegido.
    path: 'cargos/emitir',
    title: `Emitir cargos a socio · ${APP_NAME}`,
    loadComponent: () => import('./features/charges/charge-issue').then((m) => m.ChargeIssue),
  },
  {
    path: 'cobros',
    title: `Cobros · ${APP_NAME}`,
    loadComponent: () => import('./features/payments/payments').then((m) => m.Payments),
  },
  {
    // Con `?socio=` (desde la ficha) el socio viene elegido.
    path: 'cobros/nuevo',
    title: `Registrar cobro · ${APP_NAME}`,
    loadComponent: () =>
      import('./features/payments/payment-register').then((m) => m.PaymentRegister),
  },
  {
    path: 'seguimiento-de-cobradores',
    title: `Seguimiento de cobradores · ${APP_NAME}`,
    loadComponent: () =>
      import('./features/collection-follow-up/collection-follow-up').then(
        (m) => m.CollectionFollowUp,
      ),
  },
  {
    // Armar la cartera es de la US-81; hasta entonces, el lugar provisorio. El
    // seguimiento (US-83) manda el mes en `mes` y, si eligió uno, el cobrador en `cobrador`.
    path: 'cobradores/cartera',
    title: `Armar cartera · ${APP_NAME}`,
    data: { label: 'Armar cartera' },
    loadComponent: () => import('./features/coming-soon/coming-soon').then((m) => m.ComingSoon),
  },
  {
    path: 'conceptos',
    title: `Conceptos y precios · ${APP_NAME}`,
    loadComponent: () =>
      import('./features/billable-concepts/billable-concepts').then((m) => m.BillableConcepts),
  },
  {
    path: 'plan-de-cuentas',
    title: `Plan de cuentas · ${APP_NAME}`,
    loadComponent: () => import('./features/accounts/account-plan').then((m) => m.AccountPlan),
  },
  {
    path: 'cuentas-financieras',
    title: `Cuentas financieras · ${APP_NAME}`,
    loadComponent: () =>
      import('./features/financial-accounts/financial-accounts').then((m) => m.FinancialAccounts),
  },
  {
    path: 'terceros',
    title: `Terceros · ${APP_NAME}`,
    loadComponent: () =>
      import('./features/third-parties/third-parties').then((m) => m.ThirdParties),
  },
  {
    path: 'ingresos-y-egresos',
    title: `Ingresos y egresos por cuenta · ${APP_NAME}`,
    loadComponent: () => import('./features/reports/income-expense').then((m) => m.IncomeExpense),
  },
  {
    path: 'ingresos-detallados',
    title: `Ingresos detallados · ${APP_NAME}`,
    loadComponent: () => import('./features/reports/income-detail').then((m) => m.IncomeDetail),
  },
  {
    path: 'resumen-de-cuentas',
    title: `Resumen de cuenta financiera · ${APP_NAME}`,
    loadComponent: () =>
      import('./features/reports/account-statement').then((m) => m.AccountStatementPage),
  },
  {
    path: 'usuarios',
    title: `Usuarios · ${APP_NAME}`,
    loadComponent: () => import('./features/users/users').then((m) => m.Users),
  },
  {
    path: 'configuracion',
    title: `Configuración del club · ${APP_NAME}`,
    loadComponent: () =>
      import('./features/club-settings/club-settings').then((m) => m.ClubSettingsPage),
  },
];

/** Opciones del menú que todavía no tienen pantalla propia. */
const comingSoonRoutes: Routes = MENU.flatMap((section) => section.items)
  .filter((item) => item.path !== '' && !featureRoutes.some((route) => route.path === item.path))
  .map((item) => ({
    path: item.path,
    title: `${item.label} · ${APP_NAME}`,
    data: { label: item.label },
    loadComponent: () => import('./features/coming-soon/coming-soon').then((m) => m.ComingSoon),
  }));

export const routes: Routes = [
  {
    path: 'login',
    title: `Iniciar sesión · ${APP_NAME}`,
    canActivate: [guestGuard],
    loadComponent: () => import('./features/auth/login/login').then((m) => m.Login),
  },
  {
    path: '',
    canActivate: [authGuard],
    loadComponent: () => import('./layout/shell/shell').then((m) => m.Shell),
    children: [
      {
        path: '',
        pathMatch: 'full',
        title: `Panel · ${APP_NAME}`,
        loadComponent: () => import('./features/panel/panel').then((m) => m.Panel),
      },
      ...featureRoutes,
      ...comingSoonRoutes,
    ],
  },
  { path: '**', redirectTo: '' },
];
