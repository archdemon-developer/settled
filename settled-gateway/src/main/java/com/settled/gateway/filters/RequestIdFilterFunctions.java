package com.settled.gateway.filters;

import java.util.function.Function;
import org.springframework.web.servlet.function.ServerRequest;

public class RequestIdFilterFunctions {

    private RequestIdFilterFunctions() {}

    public static Function<ServerRequest, ServerRequest> forwardRequestId() {
        return request -> request.attribute(RequestIdFilter.ATTRIBUTE)
                .map(String::valueOf)
                .map(id -> ServerRequest.from(request)
                        .headers(headers -> headers.set(RequestIdFilter.REQUEST_ID_HEADER, id))
                        .build())
                .orElse(request);
    }
}
