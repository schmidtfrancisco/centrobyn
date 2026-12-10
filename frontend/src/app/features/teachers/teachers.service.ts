import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ProfilePerson } from '../../shared/profile/personal-data';
import { PersonData } from '../members/members.service';

/** `HEAD`: titular; `ASSISTANT`: ayudante. */
export type TeacherRole = 'HEAD' | 'ASSISTANT';

export interface TeacherGroup {
  id: number;
  name: string;
  role: TeacherRole;
  discipline: { id: number; name: string; icon: string; colorHex: string };
}

/** Profesor del listado, tal como lo devuelve `/api/teachers`. */
export interface TeacherListItem {
  id: number;
  firstName: string;
  lastName: string;
  phone: string | null;
  isActive: boolean;
  /** Solo los vigentes: el grupo y su disciplina están activos. */
  groups: TeacherGroup[];
}

/**
 * Otro rol vigente de la persona del profesor: socio, responsable de un socio,
 * tercero o cobrador.
 */
export type OtherRole = 'MEMBER' | 'GUARDIAN' | 'THIRD_PARTY' | 'COLLECTOR';

/**
 * Ficha del profesor (US-26), tal como la devuelve `/api/teachers/{id}`. El alta,
 * la edición, la desactivación y la reactivación (US-25) responden lo mismo.
 */
export interface TeacherProfile {
  id: number;
  isActive: boolean;
  /** Fecha de contratación; `null` si no está cargada. */
  hiredOn: string | null;
  notes: string | null;
  person: ProfilePerson;
  /** El tercero vinculado a la misma persona; `null` si no es tercero. */
  thirdParty: { id: number; legalName: string; isActive: boolean } | null;
  /** Los otros roles vigentes de la persona, en el orden del enum; vacía si solo es profesor. */
  otherRoles: OtherRole[];
}

/** Cuerpo de `POST /api/teachers`: va `personId` o `person`, uno de los dos. */
export interface CreateTeacherRequest {
  personId: number | null;
  person: PersonData | null;
  /** `AAAA-MM-DD`; hoy o antes. */
  hiredOn: string | null;
  notes: string | null;
}

/** Cuerpo de `PUT /api/teachers/{id}`: los datos de la persona cambian en todos sus roles. */
export interface UpdateTeacherRequest {
  person: PersonData;
  hiredOn: string | null;
  notes: string | null;
}

/** Un grupo vigente que impide desactivar al profesor (`TEACHER_HAS_ACTIVE_GROUPS`). */
export interface ActiveGroup {
  id: number;
  name: string;
  role: TeacherRole;
  discipline: { id: number; name: string; icon: string; colorHex: string };
}

export interface TeacherFilters {
  search: string;
  disciplineId: number | null;
  includeInactive: boolean;
}

/**
 * Cliente de `/api/teachers` (US-28: listado; US-26: ficha; US-25: administración).
 * Los errores llegan como Problem Details.
 */
@Injectable({ providedIn: 'root' })
export class TeachersService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/teachers';

  /** Los profesores y sus grupos ya vienen ordenados. Solo viajan los filtros puestos. */
  list(filters: TeacherFilters): Promise<TeacherListItem[]> {
    let params = new HttpParams();
    if (filters.search.trim()) {
      params = params.set('search', filters.search.trim());
    }
    if (filters.disciplineId !== null) {
      params = params.set('disciplineId', filters.disciplineId);
    }
    if (filters.includeInactive) {
      params = params.set('includeInactive', true);
    }
    return firstValueFrom(this.http.get<TeacherListItem[]>(this.url, { params }));
  }

  /** Falla con `TEACHER_NOT_FOUND` si el profesor no existe. */
  profile(id: string): Promise<TeacherProfile> {
    return firstValueFrom(this.http.get<TeacherProfile>(`${this.url}/${encodeURIComponent(id)}`));
  }

  /** Falla con `PERSON_ALREADY_TEACHER`, `DUPLICATE_DOCUMENT` o `FUTURE_HIRE_DATE`. */
  create(request: CreateTeacherRequest): Promise<TeacherProfile> {
    return firstValueFrom(this.http.post<TeacherProfile>(this.url, request));
  }

  /** Falla con `DUPLICATE_DOCUMENT` o `FUTURE_HIRE_DATE`. */
  update(id: number, request: UpdateTeacherRequest): Promise<TeacherProfile> {
    return firstValueFrom(this.http.put<TeacherProfile>(`${this.url}/${id}`, request));
  }

  /** Falla con `TEACHER_HAS_ACTIVE_GROUPS` si dicta algún grupo vigente. */
  deactivate(id: number): Promise<TeacherProfile> {
    return firstValueFrom(this.http.post<TeacherProfile>(`${this.url}/${id}/deactivate`, null));
  }

  reactivate(id: number): Promise<TeacherProfile> {
    return firstValueFrom(this.http.post<TeacherProfile>(`${this.url}/${id}/reactivate`, null));
  }
}
