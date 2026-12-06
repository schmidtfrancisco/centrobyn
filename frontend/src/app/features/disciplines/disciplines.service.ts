import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** Disciplina, tal como la devuelve `/api/disciplines`. */
export interface Discipline {
  id: number;
  code: string | null;
  name: string;
  description: string | null;
  /** Clave `familia:nombre` de la lista cerrada de íconos. */
  icon: string;
  /** `#RRGGBB`. */
  colorHex: string;
  isActive: boolean;
  /** `null`: no sugiere precio. Cero: sugiere gratis. */
  suggestedFeeAmount: number | null;
  incomeAccount: { id: number; numberCode: string; name: string } | null;
  /** Todos sus grupos, activos e inactivos. */
  groupsCount: number;
}

export interface DisciplineRequest {
  code: string | null;
  name: string;
  description: string | null;
  icon: string;
  colorHex: string;
  suggestedFeeAmount: number | null;
  incomeAccountId: number | null;
}

/** Cliente de `/api/disciplines` (US-17). Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class DisciplinesService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/disciplines';

  list(): Promise<Discipline[]> {
    return firstValueFrom(this.http.get<Discipline[]>(this.url));
  }

  create(request: DisciplineRequest): Promise<Discipline> {
    return firstValueFrom(this.http.post<Discipline>(this.url, request));
  }

  update(id: number, request: DisciplineRequest): Promise<Discipline> {
    return firstValueFrom(this.http.put<Discipline>(`${this.url}/${id}`, request));
  }
}
