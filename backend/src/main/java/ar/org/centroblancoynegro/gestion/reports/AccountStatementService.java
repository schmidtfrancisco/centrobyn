package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.reports.AccountStatementDtos.AccountStatement;
import ar.org.centroblancoynegro.gestion.reports.AccountStatementDtos.StatementAccount;
import ar.org.centroblancoynegro.gestion.reports.AccountStatementDtos.StatementLine;
import ar.org.centroblancoynegro.gestion.reports.AccountStatementRepository.Totals;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * El resumen de una cuenta financiera en un período (US-109): saldo inicial, entradas,
 * salidas, saldo final y el saldo después de cada línea. No escribe nada.
 */
@Service
public class AccountStatementService {

    public static final int DEFAULT_PAGE_SIZE = 25;
    private static final Set<Integer> PAGE_SIZES = Set.of(25, 50, 100);

    private final AccountStatementRepository statements;
    private final Clock clock;

    public AccountStatementService(AccountStatementRepository statements, Clock clock) {
        this.statements = statements;
        this.clock = clock;
    }

    /**
     * Las consultas, en la misma transacción de solo lectura, ven los mismos datos.
     *
     * @param from {@code AAAA-MM-DD}; {@code null}, el primer día del mes en curso
     * @param to   {@code AAAA-MM-DD}; {@code null}, el último día del mes en curso
     * @param page empieza en 0; una después de la última viene vacía, con sus saldos y totales
     */
    @Transactional(readOnly = true)
    public AccountStatement report(Integer financialAccountId, String from, String to, int page, int size) {
        ReportPeriod period = ReportPeriod.of(from, to, clock);

        List<String> fields = new ArrayList<>();
        if (financialAccountId == null) {
            fields.add("financialAccountId");
        }
        period.validate(fields);
        if (page < 0) {
            fields.add("page");
        }
        if (!PAGE_SIZES.contains(size)) {
            fields.add("size");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }

        StatementAccount account = account(financialAccountId);
        Totals totals = statements.totals(financialAccountId, period.from(), period.to());
        return new AccountStatement(period.from(), period.to(), account, totals.openingBalance(),
                totals.totalIn(), totals.totalOut(),
                totals.openingBalance().add(totals.totalIn()).subtract(totals.totalOut()),
                statements.lines(financialAccountId, period.from(), period.to(), page, size), page, size,
                totals.count());
    }

    /**
     * El resumen completo de cada cuenta, con todas sus líneas, en el orden pedido
     * (US-110). En la misma transacción de solo lectura, todas ven los mismos datos.
     * {@code page} y {@code size} dicen solo cuántas líneas son: una página con todas.
     *
     * @param ids sin repetidos ni {@code null}; una que no existe es {@code FINANCIAL_ACCOUNT_NOT_FOUND}
     */
    @Transactional(readOnly = true)
    public List<AccountStatement> fullStatements(List<Integer> ids, LocalDate from, LocalDate to) {
        List<StatementAccount> accounts = ids.stream().map(this::account).toList();
        List<AccountStatement> result = new ArrayList<>();
        for (StatementAccount account : accounts) {
            Totals totals = statements.totals(account.id(), from, to);
            List<StatementLine> lines = statements.allLines(account.id(), from, to);
            result.add(new AccountStatement(from, to, account, totals.openingBalance(), totals.totalIn(),
                    totals.totalOut(), totals.openingBalance().add(totals.totalIn()).subtract(totals.totalOut()),
                    lines, 0, lines.size(), totals.count()));
        }
        return result;
    }

    private StatementAccount account(Integer id) {
        return statements.account(id).orElseThrow(() -> new ApiException(
                ApiProblem.of(404, "La cuenta financiera no existe", "FINANCIAL_ACCOUNT_NOT_FOUND")));
    }
}
