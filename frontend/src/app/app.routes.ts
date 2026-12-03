import { Routes } from '@angular/router';
import { authGuard, guestGuard } from './core/auth/auth.guards';
import { MENU } from './layout/shell/menu';

const APP_NAME = 'Centro Blanco y Negro';

/** Opciones del menú que ya tienen pantalla propia. */
const featureRoutes: Routes = [
  {
    path: 'categorias',
    title: `Categorías · ${APP_NAME}`,
    loadComponent: () =>
      import('./features/member-categories/member-categories').then((m) => m.MemberCategories),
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
