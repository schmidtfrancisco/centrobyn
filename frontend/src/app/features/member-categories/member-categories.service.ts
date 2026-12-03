import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** Categoría de socio, tal como la devuelve `/api/member-categories`. */
export interface MemberCategory {
  id: number;
  code: string | null;
  name: string;
  description: string | null;
  /** Sin mínimo: desde cualquier edad. */
  minAge: number | null;
  /** Sin máximo: sin tope de edad. */
  maxAge: number | null;
  chargesEnrollment: boolean;
  incomeAccount: { id: number; numberCode: string; name: string } | null;
  /** Importe vigente hoy de su cuota por defecto; `null` si no tiene precio cargado. */
  currentPrice: number | null;
  /** Solo los socios activos. */
  membersCount: number;
  isActive: boolean;
}

export interface MemberCategoryRequest {
  code: string | null;
  name: string;
  description: string | null;
  minAge: number | null;
  maxAge: number | null;
  incomeAccountId: number | null;
  chargesEnrollment: boolean;
}

/** Cliente de `/api/member-categories` (US-12). Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class MemberCategoriesService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/member-categories';

  list(): Promise<MemberCategory[]> {
    return firstValueFrom(this.http.get<MemberCategory[]>(this.url));
  }

  create(request: MemberCategoryRequest): Promise<MemberCategory> {
    return firstValueFrom(this.http.post<MemberCategory>(this.url, request));
  }

  update(id: number, request: MemberCategoryRequest): Promise<MemberCategory> {
    return firstValueFrom(this.http.put<MemberCategory>(`${this.url}/${id}`, request));
  }
}
