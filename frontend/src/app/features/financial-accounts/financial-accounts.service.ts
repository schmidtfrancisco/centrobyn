import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import {
  LucideFileCheck,
  LucideHandCoins,
  LucideLandmark,
  LucideSmartphone,
  LucideVault,
  type LucideIcon,
} from '@lucide/angular';
import { firstValueFrom } from 'rxjs';

/** Tipo de cuenta financiera, igual al enum `financial_account_type` de la base. */
export type FinancialAccountType = 'CASH' | 'BANK' | 'WALLET' | 'CHECKS' | 'TO_SETTLE';

/** Cómo se muestra cada tipo, en el orden en que se ofrece. */
export const FINANCIAL_ACCOUNT_TYPES: Record<
  FinancialAccountType,
  /** `color`: clases del círculo del ícono (fondo y trazo), con los tokens `account-*` del tema. */
  { label: string; icon: LucideIcon; color: string }
> = {
  CASH: { label: 'Caja', icon: LucideVault, color: 'bg-account-cash-bg text-account-cash' },
  BANK: { label: 'Banco', icon: LucideLandmark, color: 'bg-account-bank-bg text-account-bank' },
  WALLET: {
    label: 'Billetera virtual',
    icon: LucideSmartphone,
    color: 'bg-account-wallet-bg text-account-wallet',
  },
  CHECKS: {
    label: 'Cartera de cheques',
    icon: LucideFileCheck,
    color: 'bg-account-checks-bg text-account-checks',
  },
  TO_SETTLE: {
    label: 'A liquidar',
    icon: LucideHandCoins,
    color: 'bg-account-settlement-bg text-account-settlement',
  },
};

/** Cuenta financiera, tal como la devuelve `/api/financial-accounts`. */
export interface FinancialAccount {
  id: number;
  name: string;
  code: string | null;
  accountType: FinancialAccountType;
  account: { id: number; numberCode: string; name: string };
  /** Lo que entró menos lo que salió, sin los movimientos anulados. */
  balance: number;
  /** También cuenta los movimientos anulados. */
  hasMovements: boolean;
  activeCollector: { id: number; firstName: string; lastName: string } | null;
  isActive: boolean;
}

export interface FinancialAccountRequest {
  name: string;
  code: string | null;
  accountType: FinancialAccountType;
  accountId: number;
}

/** Cliente de `/api/financial-accounts` (US-67). Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class FinancialAccountsService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/financial-accounts';

  list(): Promise<FinancialAccount[]> {
    return firstValueFrom(this.http.get<FinancialAccount[]>(this.url));
  }

  create(request: FinancialAccountRequest): Promise<FinancialAccount> {
    return firstValueFrom(this.http.post<FinancialAccount>(this.url, request));
  }

  update(id: number, request: FinancialAccountRequest): Promise<FinancialAccount> {
    return firstValueFrom(this.http.put<FinancialAccount>(`${this.url}/${id}`, request));
  }

  async deactivate(id: number): Promise<void> {
    await firstValueFrom(this.http.post<void>(`${this.url}/${id}/deactivate`, null));
  }

  async reactivate(id: number): Promise<void> {
    await firstValueFrom(this.http.post<void>(`${this.url}/${id}/reactivate`, null));
  }
}

/** Datos de una cuenta para la tarjeta de contexto: `BCO-01 · Banco` o `Sin código · Banco`. */
export function describeFinancialAccount(account: FinancialAccount): string {
  return `${account.code ?? 'Sin código'} · ${FINANCIAL_ACCOUNT_TYPES[account.accountType].label}`;
}
