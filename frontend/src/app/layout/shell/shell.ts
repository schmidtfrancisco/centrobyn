import { Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { LucideDynamicIcon } from '@lucide/angular';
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

/**
 * Marco de la aplicación: menú lateral, encabezado con el usuario y, a la
 * derecha, la pantalla de la ruta activa.
 */
@Component({
  selector: 'app-shell',
  imports: [LucideDynamicIcon, RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './shell.html',
})
export class Shell {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly menu = MENU;
  protected readonly user = this.auth.user;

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

  /** Miga de pan: la sección del menú y la opción activa. */
  protected readonly breadcrumb = computed(() => {
    const path = this.path();
    const subpage = SUBPAGES.find((page) => page.pattern.test(path));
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
