import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ExportFormat, ExportedFile, fetchFile } from '../../shared/export/export-file';

/** Los tamaños de página que acepta el resumen; el primero es el de entrada. */
export const ACCOUNT_STATEMENT_PAGE_SIZES = [25, 50, 100] as const;
export type AccountStatementPageSize = (typeof ACCOUNT_STATEMENT_PAGE_SIZES)[number];

/**
 * Una línea del resumen: un recibo, un gasto, un ingreso vario, una transferencia o
 * el saldo de arranque. Trae `amountIn` o `amountOut`, nunca los dos.
 */
export interface StatementLine {
  /** `AAAA-MM-DD`. */
  date: string;
  /** «Cobro a socios», la descripción, «Transferencia» o «Saldo de arranque». */
  detail: string;
  /** El recibo o el comprobante del proveedor; `null` si no tiene. */
  reference: string | null;
  /** La otra cuenta de una transferencia; `null` en el resto. */
  counterpartAccount: { id: number; name: string } | null;
  amountIn: number | null;
  amountOut: number | null;
  /** El saldo después de esta línea, calculado sobre todo el período. */
  balance: number;
}

/** Resumen de una cuenta, tal como lo devuelve `GET /api/reports/financial-account-statement`. */
export interface AccountStatement {
  /** `AAAA-MM-DD`, las dos incluidas. */
  from: string;
  to: string;
  financialAccount: { id: number; name: string; isActive: boolean };
  /** Al cierre del día anterior a `from`. */
  openingBalance: number;
  totalIn: number;
  totalOut: number;
  /** Al cierre de `to`. */
  closingBalance: number;
  /** La página pedida, de la más antigua a la más reciente. */
  items: StatementLine[];
  page: number;
  size: number;
  /** Cuántas líneas tiene el período, en todas las páginas. */
  total: number;
}

export interface AccountStatementQuery {
  financialAccountId: number;
  from: string;
  to: string;
  /** Empieza en 0. */
  page: number;
  size: AccountStatementPageSize;
}

/** Lo que se exporta del resumen (US-110). */
export interface AccountStatementExport {
  /** Una o varias, en el orden en que van en el archivo. */
  financialAccountIds: readonly number[];
  from: string;
  to: string;
}

/** Cliente del resumen de cuenta financiera (US-109) y su exportación (US-110). Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class AccountStatementService {
  private readonly http = inject(HttpClient);

  report(query: AccountStatementQuery): Promise<AccountStatement> {
    const params = new HttpParams()
      .set('financialAccountId', query.financialAccountId)
      .set('from', query.from)
      .set('to', query.to)
      .set('page', query.page)
      .set('size', query.size);
    return firstValueFrom(
      this.http.get<AccountStatement>('/api/reports/financial-account-statement', { params }),
    );
  }

  /** Un resumen por cuenta, con todas sus líneas, como archivo (US-110). */
  export(request: AccountStatementExport, format: ExportFormat): Promise<ExportedFile> {
    const params = new HttpParams()
      .set('format', format)
      .set('from', request.from)
      .set('to', request.to)
      .set('financialAccountIds', request.financialAccountIds.join(','));
    return fetchFile(
      this.http,
      '/api/reports/financial-account-statement/export',
      params,
      `resumen-de-cuentas_${request.from}_${request.to}.${format}`,
    );
  }
}
