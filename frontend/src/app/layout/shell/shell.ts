import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  LucideArrowLeft,
  LucideDynamicIcon,
  LucidePanelLeftClose,
  LucidePanelLeftOpen,
} from '@lucide/angular';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { AuthService, UserRole } from '../../core/auth/auth.service';
import { MENU, SUBPAGES } from './menu';

/** Nombre de cada rol tal como se muestra debajo del usuario. */
const ROLE_LABELS: Record<UserRole, string> = {
  ADMIN: 'Administración',
  STAFF: 'Secretaría',
  GATEKEEPER: 'Portería',
  TEACHER: 'Profesor',
  MEMBER: 'Socio',
  ACCOUNTANT: 'Contaduría',
  COLLECTOR: 'Cobrador',
};

/** Dónde queda guardado, en este navegador, si el menú lateral está reducido. */
const SIDEBAR_KEY = 'sidebar-collapsed';

/**
 * Marco de la aplicación: menú lateral, encabezado con el usuario y, a la
 * derecha, la pantalla de la ruta activa. El menú se puede reducir a solo el
 * logo y los íconos; queda así al volver a entrar.
 */
@Component({
  selector: 'app-shell',
  imports: [LucideArrowLeft, LucideDynamicIcon, RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './shell.html',
})
export class Shell {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly menu = MENU;
  protected readonly user = this.auth.user;
  protected readonly canRegisterPayment = computed(() =>
    this.user()?.roles.some((role) => role === 'ADMIN' || role === 'STAFF'),
  );
  protected readonly collapseIcon = LucidePanelLeftClose;
  protected readonly expandIcon = LucidePanelLeftOpen;

  protected readonly collapsed = signal(readCollapsed());

  protected toggleSidebar(): void {
    const collapsed = !this.collapsed();
    this.collapsed.set(collapsed);
    try {
      localStorage.setItem(SIDEBAR_KEY, collapsed ? '1' : '0');
    } catch {
      // Sin almacenamiento (modo privado estricto): vale solo para esta visita.
    }
  }

  protected readonly initials = computed(() => {
    const user = this.user();
    return user ? `${user.firstName.charAt(0)}${user.lastName.charAt(0)}`.toUpperCase() : '';
  });

  protected readonly roleLabel = computed(() => {
    const role = this.user()?.roles[0];
    return role ? ROLE_LABELS[role] : '';
  });

  private readonly path = toSignal(
    this.router.events.pipe(
      filter((event) => event instanceof NavigationEnd),
      map(() => this.currentPath()),
    ),
    { initialValue: this.currentPath() },
  );

  private readonly subpage = computed(() => {
    const path = this.path();
    return SUBPAGES.find((page) => page.pattern.test(path));
  });

  /** Enlace para volver al listado, debajo de la miga de pan (en las fichas). */
  protected readonly back = computed(() => this.subpage()?.back);

  /** Miga de pan: la sección del menú y la opción activa. */
  protected readonly breadcrumb = computed(() => {
    const path = this.path();
    const subpage = this.subpage();
    if (subpage) {
      return subpage.breadcrumb;
    }
    for (const section of this.menu) {
      const item = section.items.find((i) => i.path === path);
      if (item) {
        return section.title && section.title !== item.label
          ? `${section.title} / ${item.label}`
          : item.label;
      }
    }
    return '';
  });

  private currentPath(): string {
    return this.router.url.split(/[?#]/)[0].replace(/^\//, '');
  }
}

function readCollapsed(): boolean {
  try {
    return localStorage.getItem(SIDEBAR_KEY) === '1';
  } catch {
    return false;
  }
}
