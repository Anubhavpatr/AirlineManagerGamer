package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.network.application.port.in.GetAuditsQuery;
import com.airlinemanager.network.application.port.in.RequestAuditCommand;
import com.airlinemanager.network.application.port.in.RequestAuditUseCase;
import com.airlinemanager.network.domain.exception.AuditNotFoundException;
import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * A player's paid route audits (ADR 0015). The player id comes only from the validated JWT ({@code sub}).
 *
 * <p><b>Deprecated since round 7</b> (ADR 0015 amendment, ADR 0023): market studies moved to
 * {@code /api/operations/audits}. Every answer carries {@value #DEPRECATION_HEADER}{@code : true} and a
 * {@code Link} to the successor; the endpoints keep working (clients only read old audits). Removal
 * is a later round.
 */
@RestController
@RequestMapping("/api/network/audits")
class AuditController {

    static final String DEPRECATION_HEADER = "Deprecation";
    static final String SUCCESSOR_LINK = "</api/operations/audits>; rel=\"successor-version\"";

    private final RequestAuditUseCase requestAudit;
    private final GetAuditsQuery getAudits;

    AuditController(RequestAuditUseCase requestAudit, GetAuditsQuery getAudits) {
        this.requestAudit = requestAudit;
        this.getAudits = getAudits;
    }

    /** Runs before every handler of this controller, so errors are marked too. */
    @ModelAttribute
    void markDeprecated(HttpServletResponse response) {
        response.setHeader(DEPRECATION_HEADER, "true");
        response.setHeader("Link", SUCCESSOR_LINK);
    }

    /** {@code 202}: the audit waits for the fee; its result appears when the wallet has taken it. */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    RequestAuditResponse request(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody RequestAuditRequest request) {
        return RequestAuditResponse.from(requestAudit.request(
                new RequestAuditCommand(player(jwt), Iata.parse(request.from()), Iata.parse(request.to()))));
    }

    /** Newest first; {@code from} and {@code to} are optional filters. */
    @GetMapping
    List<AuditResponse> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String from,
                             @RequestParam(required = false) String to) {
        return getAudits.listAudits(player(jwt), iataOrNull(from), iataOrNull(to)).stream()
                .map(AuditResponse::from).toList();
    }

    @GetMapping("/{id}")
    AuditResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        return AuditResponse.from(getAudits.getAudit(player(jwt), auditId(id)));
    }

    private static Iata iataOrNull(String raw) {
        return raw == null || raw.isBlank() ? null : Iata.parse(raw);
    }

    private static PlayerId player(Jwt jwt) {
        return PlayerId.of(jwt.getSubject());
    }

    /** A malformed id cannot name an audit: same answer as an unknown one. */
    private static AuditId auditId(String id) {
        try {
            return AuditId.of(id);
        } catch (InvariantViolationException e) {
            throw new AuditNotFoundException(id);
        }
    }
}
