import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** Cuerpo de `POST /api/enrollments`. */
export interface CreateEnrollmentRequest {
  memberId: number;
  disciplineGroupId: number;
  /** `AAAA-MM-DD`. */
  enrolledOn: string;
  /** La tarifa fija; `null`: se le cobra la que le corresponda por su categoría. */
  conceptId: number | null;
}

/** Algo para saber que no impidió inscribir. */
export type EnrollmentWarning =
  | { code: 'CAPACITY_EXCEEDED'; details: { capacity: number; activeEnrollments: number } }
  | {
      code: 'AGE_OUT_OF_RANGE';
      details: { age: number; minAge: number | null; maxAge: number | null };
    }
  /** `concept`: el que no tiene precio; `null` si el grupo no tiene tarifa para el socio. */
  | { code: 'NO_CURRENT_PRICE'; details: { concept: { id: number; name: string | null } | null } };

export interface CreatedEnrollment {
  id: number;
  enrolledOn: string;
  endedOn: string | null;
  isActive: boolean;
  member: { id: number; memberNumber: number; firstName: string; lastName: string };
  group: { id: number; name: string; discipline: { id: number; name: string } };
  /** `null`: sin tarifa fija. */
  concept: { id: number; name: string | null } | null;
  warnings: EnrollmentWarning[];
}

/** La inscripción con su fecha de baja; sigue activa si es posterior a hoy. */
export type EndedEnrollment = Omit<CreatedEnrollment, 'endedOn' | 'concept' | 'warnings'> & {
  endedOn: string;
};

/** Cliente de `/api/enrollments` (US-29 y US-30). Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class EnrollmentsService {
  private readonly http = inject(HttpClient);

  create(request: CreateEnrollmentRequest): Promise<CreatedEnrollment> {
    return firstValueFrom(this.http.post<CreatedEnrollment>('/api/enrollments', request));
  }

  /** @param endedOn `AAAA-MM-DD`; reemplaza a la baja programada, si había una */
  end(id: number, endedOn: string): Promise<EndedEnrollment> {
    return firstValueFrom(
      this.http.post<EndedEnrollment>(`/api/enrollments/${id}/end`, { endedOn }),
    );
  }
}
