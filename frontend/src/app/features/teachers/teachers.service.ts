import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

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

export interface TeacherFilters {
  search: string;
  disciplineId: number | null;
  includeInactive: boolean;
}

/** Cliente de `/api/teachers` (US-28). Los errores llegan como Problem Details. */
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
}
