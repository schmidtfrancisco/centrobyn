import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ProfilePerson } from '../../shared/profile/personal-data';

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

/** Ficha del profesor (US-26), tal como la devuelve `/api/teachers/{id}`. */
export interface TeacherProfile {
  id: number;
  isActive: boolean;
  /** Fecha de contratación; `null` si no está cargada. */
  hiredOn: string | null;
  notes: string | null;
  person: ProfilePerson;
  /** El tercero vinculado a la misma persona; `null` si no es tercero. */
  thirdParty: { id: number; legalName: string; isActive: boolean } | null;
}

export interface TeacherFilters {
  search: string;
  disciplineId: number | null;
  includeInactive: boolean;
}

/** Cliente de `/api/teachers` (US-28: listado; US-26: ficha). Los errores llegan como Problem Details. */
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
}
