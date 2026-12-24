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

/** Datos de un grupo, tal como los devuelve `/api/discipline-groups/{id}`. */
export interface DisciplineGroup {
  id: number;
  discipline: { id: number; name: string; icon: string; colorHex: string; isActive: boolean };
  name: string;
  minAge: number | null;
  maxAge: number | null;
  gender: GroupGender | null;
  /** `null`: sin límite. */
  capacity: number | null;
  isActive: boolean;
  incomeAccount: { id: number; numberCode: string; name: string } | null;
  /** Del 1 al 12. */
  billingMonths: number[];
  /** Sin las inscripciones que ya terminaron. */
  activeEnrollments: number;
}

/** Una inscripción al grupo, tal como la devuelve `/api/discipline-groups/{id}/enrollments` (US-32). */
export interface GroupEnrollment {
  /** El de la inscripción. */
  id: number;
  enrolledOn: string;
  /** `null` si no tiene fecha de baja. */
  endedOn: string | null;
  /** Sin fecha de baja o con una posterior a hoy. */
  isActive: boolean;
  member: { id: number; memberNumber: number; firstName: string; lastName: string };
}

export interface EndGroupEnrollmentsRequest {
  endedOn: string;
  enrollmentIds: number[];
}

export interface EndGroupEnrollmentsResult {
  endedOn: string;
  count: number;
  enrollments: (GroupEnrollment & { endedOn: string })[];
}

/** Lo que se puede editar después del alta. */
export interface UpdateDisciplineGroupRequest {
  name: string;
  minAge: number | null;
  maxAge: number | null;
  gender: GroupGender | null;
  capacity: number | null;
  incomeAccountId: number | null;
}

export interface CreateDisciplineGroupRequest extends UpdateDisciplineGroupRequest {
  disciplineId: number;
  /** `null`: sin precio. Cero: sin arancel. */
  price: number | null;
  billingMonths: number[];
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

/** Cliente de `/api/discipline-groups` (US-35, US-19, US-22 y US-32). Los errores llegan como Problem Details. */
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

  /** Falla con `GROUP_NOT_FOUND` si el grupo no existe. */
  get(id: number | string): Promise<DisciplineGroup> {
    return firstValueFrom(this.http.get<DisciplineGroup>(`${this.url}/${encodeURIComponent(id)}`));
  }

  /**
   * Primero las vigentes y después las cerradas, cada parte por apellido y nombre.
   * Sin `includeClosed`, solo las vigentes.
   */
  listEnrollments(id: number, includeClosed: boolean): Promise<GroupEnrollment[]> {
    const params = includeClosed ? new HttpParams().set('includeClosed', 'true') : undefined;
    return firstValueFrom(
      this.http.get<GroupEnrollment[]>(`${this.url}/${id}/enrollments`, { params }),
    );
  }

  endEnrollments(
    id: number,
    request: EndGroupEnrollmentsRequest,
  ): Promise<EndGroupEnrollmentsResult> {
    return firstValueFrom(
      this.http.post<EndGroupEnrollmentsResult>(`${this.url}/${id}/enrollments/end`, request),
    );
  }

  create(request: CreateDisciplineGroupRequest): Promise<DisciplineGroup> {
    return firstValueFrom(this.http.post<DisciplineGroup>(this.url, request));
  }

  deactivate(id: number): Promise<DisciplineGroup> {
    return firstValueFrom(this.http.post<DisciplineGroup>(`${this.url}/${id}/deactivate`, null));
  }

  reactivate(id: number): Promise<DisciplineGroup> {
    return firstValueFrom(this.http.post<DisciplineGroup>(`${this.url}/${id}/reactivate`, null));
  }

  update(id: number, request: UpdateDisciplineGroupRequest): Promise<DisciplineGroup> {
    return firstValueFrom(this.http.put<DisciplineGroup>(`${this.url}/${id}`, request));
  }
}
