package com.settled.gateway.configuration;

import static com.settled.gateway.filters.RequestIdFilterFunctions.forwardRequestId;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.web.servlet.function.RequestPredicates.path;

import com.settled.gateway.errors.GatewayError;
import com.settled.gateway.errors.GatewayErrorCode;
import com.settled.gateway.filters.RequestIdFilter;
import java.net.http.HttpTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

@Configuration
public class LedgerRouteConfiguration {

    private static final Logger log = LoggerFactory.getLogger(LedgerRouteConfiguration.class);

    private final String ledgerUrl;

    public LedgerRouteConfiguration(@Value("${settled.gateway.ledger-url}") String ledgerUrl) {
        this.ledgerUrl = ledgerUrl;
    }

    @Bean
    public RouterFunction<ServerResponse> ledgerRoute() {
        return route("ledger")
                .route(path("/api/**"), http())
                .before(uri(ledgerUrl))
                .before(forwardRequestId())
                .onError(ResourceAccessException.class::isInstance, this::ledgerFailed)
                .build();
    }

    @Bean
    public RouterFunction<ServerResponse> ledgerDocsRoute() {
        return route("ledger-docs")
                .route(path("/swagger-ui.html").or(path("/swagger-ui/**")).or(path("/v3/api-docs/**")), http())
                .before(uri(ledgerUrl))
                .before(forwardRequestId())
                .onError(ResourceAccessException.class::isInstance, this::ledgerFailed)
                .build();
    }

    private ServerResponse ledgerFailed(Throwable e, ServerRequest request) {
        log.warn("Ledger call failed: {} {}", request.method(), request.path(), e);
        GatewayErrorCode errorCode =
                isTimeout(e) ? GatewayErrorCode.LEDGER_TIMEOUT : GatewayErrorCode.LEDGER_UNAVAILABLE;
        String requestId = request.attribute(RequestIdFilter.ATTRIBUTE)
                .map(String::valueOf)
                .orElse(null);
        return errorResponse(errorCode, requestId);
    }

    private static boolean isTimeout(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof HttpTimeoutException) {
                return true;
            }
        }
        return false;
    }

    private static ServerResponse errorResponse(GatewayErrorCode errorCode, String requestId) {
        return ServerResponse.status(errorCode.status())
                .contentType(MediaType.APPLICATION_JSON)
                .body(GatewayError.of(errorCode, requestId));
    }
}
