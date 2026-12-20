import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** Lo que entró o salió de una cuenta del plan en el período. */
export interface AccountAmount {
  account: { id: number; numberCode: string; name: string; isActive: boolean };
  amount: number;
}

/** Ingresos y egresos por cuenta, tal como los devuelve `GET /api/reports/income-expense`. */
export interface IncomeExpenseReport {
  /** `AAAA-MM-DD`, las dos incluidas. */
  from: string;
  to: string;
  /** Por número de cuenta, solo las que tuvieron movimientos. */
  income: AccountAmount[];
  expenses: AccountAmount[];
  totalIncome: number;
  totalExpenses: number;
  /** Recursos menos gastos. */
  result: number;
}

export interface IncomeExpenseQuery {
  from: string;
  to: string;
  /** Vacío: todas. */
  accountIds: readonly number[];
}

/** Cliente del reporte de ingresos y egresos (US-107). Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class IncomeExpenseService {
  private readonly http = inject(HttpClient);

  report(query: IncomeExpenseQuery): Promise<IncomeExpenseReport> {
    let params = new HttpParams().set('from', query.from).set('to', query.to);
    if (query.accountIds.length) {
      params = params.set('accountIds', query.accountIds.join(','));
    }
    return firstValueFrom(
      this.http.get<IncomeExpenseReport>('/api/reports/income-expense', { params }),
    );
  }
}
