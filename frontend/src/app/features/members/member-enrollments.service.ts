import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** Una inscripción del socio, tal como la devuelve `/api/members/{memberId}/enrollments` (US-31). */
export interface MemberEnrollment {
  /** El de la inscripción. */
  id: number;
  enrolledOn: string;
  /** `null` si no tiene fecha de baja. */
  endedOn: string | null;
  /** Sin fecha de baja o con una posterior a hoy. */
  isActive: boolean;
  group: {
    id: number;
    name: string;
    discipline: { id: number; name: string; icon: string; colorHex: string };
  };
}

/** Cliente de las actividades de un socio (US-31). */
@Injectable({ providedIn: 'root' })
export class MemberEnrollmentsService {
  private readonly http = inject(HttpClient);

  /**
   * Primero las vigentes y después las cerradas, cada parte con la más reciente arriba.
   * Sin `includeClosed`, solo las vigentes.
   */
  list(memberId: number, includeClosed: boolean): Promise<MemberEnrollment[]> {
    const params = includeClosed ? new HttpParams().set('includeClosed', 'true') : undefined;
    return firstValueFrom(
      this.http.get<MemberEnrollment[]>(`/api/members/${memberId}/enrollments`, { params }),
    );
  }
}
