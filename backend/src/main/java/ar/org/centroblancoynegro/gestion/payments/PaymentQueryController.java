package ar.org.centroblancoynegro.gestion.payments;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.payments.PaymentQueryDtos.Detail;
import ar.org.centroblancoynegro.gestion.payments.PaymentQueryDtos.Page;
import ar.org.centroblancoynegro.gestion.payments.PaymentSearch.Params;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(PaymentController.PATH)
public class PaymentQueryController {
    private final PaymentQueryService payments;

    public PaymentQueryController(PaymentQueryService payments) {
        this.payments = payments;
    }

    @GetMapping
    public Page list(@ModelAttribute Params filter, BindingResult binding) {
        requireValidBinding(binding);
        return payments.list(filter);
    }

    @GetMapping("/{id}")
    public Detail detail(@PathVariable long id) {
        return payments.detail(id);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@ModelAttribute Params filter, BindingResult binding,
                                         @RequestParam(required = false) String format,
                                         @AuthenticationPrincipal AuthenticatedUser user) {
        requireValidBinding(binding);
        return payments.export(filter, format, user).toResponse();
    }

    private static void requireValidBinding(BindingResult binding) {
        if (binding.hasErrors()) {
            throw new ApiException(ApiExceptionHandler.validationError(binding.getFieldErrors().stream()
                    .map(error -> error.getField()).distinct().toList()));
        }
    }
}
