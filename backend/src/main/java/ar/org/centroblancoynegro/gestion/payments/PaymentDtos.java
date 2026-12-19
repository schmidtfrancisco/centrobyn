package ar.org.centroblancoynegro.gestion.payments;

import ar.org.centroblancoynegro.gestion.checks.CheckDtos.CheckRequest;
import ar.org.centroblancoynegro.gestion.checks.CheckDtos.CheckResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Cuerpos de pedido y respuesta de {@code /api/payments} (US-51 y US-59). */
public final class PaymentDtos {

    private PaymentDtos() {
    }

    /**
     * El total no viaja: lo calcula el servidor.
     *
     * @param payerPersonId a nombre de quién sale el recibo; {@code null}, sin pagador
     * @param check         obligatorio si la cuenta es de cheques en cartera; si no, {@code null}
     */
    public record PaymentRequest(Integer memberId, List<Long> chargeIds, Integer payerPersonId,
                                 Integer paymentMethodId, Integer financialAccountId, LocalDate paidOn,
                                 CheckRequest check) {
    }

    public record PersonReference(Integer id, String firstName, String lastName) {
    }

    public record NamedReference(Integer id, String name) {
    }

    public record PaidCharge(Long id, String description, BigDecimal amount) {
    }

    /**
     * El pago registrado, con lo que lleva el recibo.
     *
     * @param payer      {@code null} si quedó sin pagador
     * @param receivedBy el usuario que lo cobró
     * @param charges    del período más viejo al más reciente
     * @param emailedTo  el correo al que se encoló el recibo; {@code null} si no se encoló
     * @param check      el cheque con que se pagó, ya en cartera; {@code null} si se pagó de otra forma
     */
    public record PaymentResponse(Long id, String receiptNumber, LocalDate paidOn, BigDecimal totalAmount,
                                  PersonReference payer, NamedReference paymentMethod,
                                  NamedReference financialAccount, PersonReference receivedBy,
                                  List<PaidCharge> charges, String emailedTo, CheckResponse check) {
    }
}
