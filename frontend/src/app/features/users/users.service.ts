import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { UserRole } from '../../core/auth/auth.service';
import { DocumentType } from '../../shared/format/person';
import { MemberStatus } from '../members/members.service';

/** Roles que asigna el administrador, en el orden en que se ofrecen. */
export const ASSIGNABLE_ROLES = [
  'ADMIN',
  'STAFF',
  'GATEKEEPER',
  'ACCOUNTANT',
  'COLLECTOR',
] as const;
export type AssignableRole = (typeof ASSIGNABLE_ROLES)[number];

/**
 * Estado calculado por la API. Si corresponden varios, gana el primero de este
 * orden: desactivado, bloqueado, sin activar, activo.
 */
export type UserStatus = 'ACTIVE' | 'PENDING' | 'LOCKED' | 'INACTIVE';

/** La persona del usuario, con lo que hace falta para mostrarla y avisar. */
export interface UserPerson {
  id: number;
  firstName: string;
  lastName: string;
  documentType: DocumentType | null;
  documentNumber: string | null;
  member: { id: number; memberNumber: number; status: MemberStatus } | null;
  /** Sin alta en Cobradores, el rol de cobrador no ve ninguna cartera. */
  isCollector: boolean;
}

/** Un usuario (`GET /api/users`); también la respuesta de cada acción. */
export interface User {
  id: number;
  email: string;
  /** En el orden del enum. */
  roles: UserRole[];
  status: UserStatus;
  /** Instante ISO, o `null`. */
  lockedUntil: string | null;
  /** Instante ISO, o `null` si nunca entró. */
  lastLoginAt: string | null;
  person: UserPerson;
}

export interface NewPerson {
  firstName: string;
  lastName: string;
  documentType: DocumentType | null;
  documentNumber: string | null;
}

/** Cuerpo de `POST /api/users`: `personId` o `person`, nunca los dos. */
export interface CreateUserRequest {
  personId: number | null;
  person: NewPerson | null;
  email: string;
  roles: AssignableRole[];
}

export interface UpdateUserRequest {
  email: string;
  roles: UserRole[];
}

export type UserAction = 'deactivate' | 'reactivate' | 'unlock' | 'send-link';

/** Cliente de `/api/users` (US-96). Solo el administrador. Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class UsersService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/users';

  list(): Promise<User[]> {
    return firstValueFrom(this.http.get<User[]>(this.url));
  }

  create(request: CreateUserRequest): Promise<User> {
    return firstValueFrom(this.http.post<User>(this.url, request));
  }

  update(id: number, request: UpdateUserRequest): Promise<User> {
    return firstValueFrom(this.http.put<User>(`${this.url}/${id}`, request));
  }

  run(id: number, action: UserAction): Promise<User> {
    return firstValueFrom(this.http.post<User>(`${this.url}/${id}/${action}`, null));
  }
}
