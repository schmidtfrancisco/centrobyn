import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** Tipo de cuenta, igual al enum `account_type` de la base. */
export type AccountType = 'ASSET' | 'LIABILITY' | 'EQUITY' | 'INCOME' | 'EXPENSE';

/** Cómo se muestra cada tipo, en el orden en que se ofrece. */
export const ACCOUNT_TYPE_LABELS: Record<AccountType, string> = {
  ASSET: 'Activo',
  LIABILITY: 'Pasivo',
  EQUITY: 'Patrimonio neto',
  INCOME: 'Ingreso',
  EXPENSE: 'Egreso',
};

/** Cuenta del plan, tal como la devuelve `/api/accounts`. */
export interface Account {
  id: number;
  parentId: number | null;
  numberCode: string;
  code: string | null;
  name: string;
  accountType: AccountType | null;
  isPostable: boolean;
  isActive: boolean;
}

export interface CreateAccountRequest {
  parentId: number | null;
  numberCode: string;
  code: string | null;
  name: string;
  accountType: AccountType | null;
  isPostable: boolean;
}

export interface UpdateAccountRequest {
  name: string;
  accountType: AccountType | null;
  isPostable: boolean;
}

/** Cliente de `/api/accounts` (US-63). Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class AccountsService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/accounts';

  list(): Promise<Account[]> {
    return firstValueFrom(this.http.get<Account[]>(this.url));
  }

  create(request: CreateAccountRequest): Promise<Account> {
    return firstValueFrom(this.http.post<Account>(this.url, request));
  }

  update(id: number, request: UpdateAccountRequest): Promise<Account> {
    return firstValueFrom(this.http.put<Account>(`${this.url}/${id}`, request));
  }

  async deactivate(id: number): Promise<void> {
    await firstValueFrom(this.http.post<void>(`${this.url}/${id}/deactivate`, null));
  }

  async reactivate(id: number): Promise<void> {
    await firstValueFrom(this.http.post<void>(`${this.url}/${id}/reactivate`, null));
  }

  async remove(id: number): Promise<void> {
    await firstValueFrom(this.http.delete<void>(`${this.url}/${id}`));
  }
}
