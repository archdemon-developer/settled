package com.settled.gateway.configuration;

import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.web.servlet.function.RequestPredicates.path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

@Configuration
public class LedgerRouteConfiguration {

    @Bean
    public RouterFunction<ServerResponse> ledgerRoute(@Value("${settled.gateway.ledger-url}") String ledgerUrl) {
        return route("ledger")
                .route(path("/api/**"), http())
                .before(uri(ledgerUrl))
                .build();
    }
}
