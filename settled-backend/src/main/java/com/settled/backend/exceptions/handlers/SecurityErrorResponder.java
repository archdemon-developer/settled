package com.settled.backend.exceptions.handlers;

import com.settled.backend.enums.ErrorCode;
import com.settled.backend.models.ErrorDetails;
import com.settled.backend.models.ResponseWrapper;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Component
@RequiredArgsConstructor
public class SecurityErrorResponder implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;
    private final AuthenticationEntryPoint bearerEntryPoint = new BearerTokenAuthenticationEntryPoint();

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException, ServletException {
        log.atWarn()
                .addKeyValue("errorCode", ErrorCode.UNAUTHENTICATED.getCode())
                .log("Authentication failed");
        log.atDebug()
                .addKeyValue("reason", Objects.toString(exception.getMessage(), ""))
                .log("Authentication failure detail");
        bearerEntryPoint.commence(request, response, exception);
        write(response, ErrorCode.UNAUTHENTICATED);
    }

    private void write(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        ErrorDetails error = ErrorDetails.builder()
                .errorCode(errorCode.getCode())
                .message(errorCode.getMessage())
                .build();
        response.setStatus(errorCode.getHttpStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8);
        objectMapper.writeValue(
                response.getWriter(),
                ResponseWrapper.error(errorCode.getHttpStatus().value(), error));
    }
}
