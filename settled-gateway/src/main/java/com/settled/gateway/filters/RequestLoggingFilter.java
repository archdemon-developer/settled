package com.settled.gateway.filters;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class RequestLoggingFilter extends OncePerRequestFilter {

    public static final String ROUTE_ATTRIBUTE = "settled.gateway.route";

    private static final String HEALTH_PATH = "/actuator/health";
    private static final String UNMATCHED = "unmatched";

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().startsWith(HEALTH_PATH);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        long start = System.nanoTime();
        try {
            filterChain.doFilter(request, response);
        } finally {
            long durationMs = (System.nanoTime() - start) / 1_000_000;
            log.atInfo()
                    .addKeyValue("method", request.getMethod())
                    .addKeyValue("route", route(request))
                    .addKeyValue("status", response.getStatus())
                    .addKeyValue("durationMs", durationMs)
                    .log("Request completed");
            String query = request.getQueryString();
            log.atDebug()
                    .addKeyValue("path", request.getRequestURI())
                    .addKeyValue("query", query == null ? "" : query)
                    .log("Request detail");
        }
    }

    private static String route(HttpServletRequest request) {
        Object route = request.getAttribute(ROUTE_ATTRIBUTE);
        return route != null ? route.toString() : UNMATCHED;
    }
}
