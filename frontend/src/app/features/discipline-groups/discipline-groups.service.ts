import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export type GroupGender = 'FEMALE' | 'MALE' | 'MIXED';

/** Grupo del listado, tal como lo devuelve `/api/discipline-groups`. */
export interface DisciplineGroupListItem {
  id: number;
  name: string;
  discipline: { id: number; name: string; icon: string; colorHex: string; isActive: boolean };
  minAge: number | null;
  maxAge: number | null;
  gender: GroupGender | null;
  /** `null`: sin límite. */
  capacity: number | null;
  /** Sin las inscripciones que ya terminaron. */
  activeEnrollments: number;
  isActive: boolean;
  headTeacher: { id: number; firstName: string; lastName: string } | null;
}

export interface DisciplineGroupFilters {
  search: string;
  disciplineId: number | null;
  gender: GroupGender | null;
  /** Solo los que tienen lugar; los que no tienen cupo aparecen siempre. */
  withCapacity: boolean;
  /** Suma los grupos inactivos y los de disciplinas inactivas. */
  includeInactive: boolean;
}

/** Cliente de `/api/discipline-groups` (US-35). */
@Injectable({ providedIn: 'root' })
export class DisciplineGroupsService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/discipline-groups';

  /** Por disciplina y, dentro de cada una, por nombre. Solo viajan los filtros puestos. */
  list(filters: DisciplineGroupFilters): Promise<DisciplineGroupListItem[]> {
    let params = new HttpParams();
    if (filters.search.trim()) {
      params = params.set('search', filters.search.trim());
    }
    if (filters.disciplineId !== null) {
      params = params.set('disciplineId', filters.disciplineId);
    }
    if (filters.gender !== null) {
      params = params.set('gender', filters.gender);
    }
    if (filters.withCapacity) {
      params = params.set('withCapacity', true);
    }
    if (filters.includeInactive) {
      params = params.set('includeInactive', true);
    }
    return firstValueFrom(this.http.get<DisciplineGroupListItem[]>(this.url, { params }));
  }
}
