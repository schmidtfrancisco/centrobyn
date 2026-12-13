import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ProfilePerson } from '../../shared/profile/personal-data';
import { PersonData } from './members.service';

/** Otro rol vigente de la persona de un responsable: socio, profesor, tercero o cobrador. */
export type GuardianRole = 'MEMBER' | 'TEACHER' | 'THIRD_PARTY' | 'COLLECTOR';

/** Un responsable del socio, tal como lo devuelve `/api/members/{memberId}/guardians` (US-9). */
export interface Guardian {
  /** El del vínculo, no el de la persona. */
  id: number;
  relationship: string | null;
  isPrimary: boolean;
  person: ProfilePerson;
  /** Los roles vigentes de la persona además de ser responsable. */
  otherRoles: GuardianRole[];
  /** Todos los socios de los que es responsable, este incluido. */
  guardianOf: { memberId: number; firstName: string; lastName: string }[];
}

/** Cuerpo de `POST /api/members/{memberId}/guardians`: va `personId` o `person`, uno de los dos. */
export interface LinkGuardianRequest {
  personId: number | null;
  person: PersonData | null;
  /** Con `personId`: solo los datos que le faltan a la persona. */
  complete: { birthDate: string | null; email: string | null; phone: string | null } | null;
  relationship: string | null;
  /** Crear la persona aunque otra ya tenga ese mail. */
  allowDuplicateEmail: boolean;
}

/** Cuerpo de `PUT /api/members/{memberId}/guardians/{id}`: los datos de la persona cambian en todos sus roles. */
export interface UpdateGuardianRequest {
  person: PersonData;
  relationship: string | null;
}

/** Cliente de los responsables de un socio (US-9). */
@Injectable({ providedIn: 'root' })
export class GuardiansService {
  private readonly http = inject(HttpClient);

  private url(memberId: number): string {
    return `/api/members/${memberId}/guardians`;
  }

  list(memberId: number): Promise<Guardian[]> {
    return firstValueFrom(this.http.get<Guardian[]>(this.url(memberId)));
  }

  link(memberId: number, request: LinkGuardianRequest): Promise<Guardian> {
    return firstValueFrom(this.http.post<Guardian>(this.url(memberId), request));
  }

  update(memberId: number, id: number, request: UpdateGuardianRequest): Promise<Guardian> {
    return firstValueFrom(this.http.put<Guardian>(`${this.url(memberId)}/${id}`, request));
  }

  /** Devuelve todos los responsables, con el primario ya cambiado. */
  makePrimary(memberId: number, id: number): Promise<Guardian[]> {
    return firstValueFrom(
      this.http.post<Guardian[]>(`${this.url(memberId)}/${id}/make-primary`, null),
    );
  }

  /** `newPrimaryId` es obligatorio solo al desvincular al primario. */
  unlink(memberId: number, id: number, newPrimaryId: number | null): Promise<void> {
    const params =
      newPrimaryId === null ? undefined : new HttpParams().set('newPrimaryId', newPrimaryId);
    return firstValueFrom(this.http.delete<void>(`${this.url(memberId)}/${id}`, { params }));
  }
}
