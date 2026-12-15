package com.settled.backend.controllers;

import static com.settled.backend.configuration.TestAuthorities.jwtWith;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.settled.backend.configurations.SecurityConfiguration;
import com.settled.backend.exceptions.handlers.SecurityErrorResponder;
import com.settled.backend.services.AccountService;
import com.settled.backend.services.LedgerService;
import com.settled.backend.services.TransactionService;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@WebMvcTest
@ActiveProfiles("test")
@Import({SecurityConfiguration.class, SecurityErrorResponder.class})
public class AuthorizationMatrixTests {

    private static final String ID = "3f2b8c1e-5d4a-4e7b-9c6d-1a2b3c4d5e6f";

    private static final String ACCOUNT_BODY = """
            {"code": "ACC001", "name": "Cash", "type": "SAVINGS"}
            """;

    private static final String TRANSACTION_BODY = """
            {"reference": "TXN001", "description": "Test", "postedAt": "2026-10-28T10:00:00.000Z"}
            """;

    private static final String POSTING_BODY = """
            {"accountId": "%s", "amount": "100.00", "direction": "DEBIT"}
            """.formatted(ID);

    private static final List<Endpoint> ENDPOINTS = List.of(
            new Endpoint(HttpMethod.POST, "/api/v1/accounts", "/api/v1/accounts", ACCOUNT_BODY, "LEDGER_ADMIN", 201),
            new Endpoint(HttpMethod.GET, "/api/v1/accounts/{id}", "/api/v1/accounts/" + ID, null, "LEDGER_READ", 200),
            new Endpoint(
                    HttpMethod.GET,
                    "/api/v1/accounts/code/{code}",
                    "/api/v1/accounts/code/ACC001",
                    null,
                    "LEDGER_READ",
                    200),
            new Endpoint(HttpMethod.GET, "/api/v1/accounts", "/api/v1/accounts", null, "LEDGER_READ", 200),
            new Endpoint(
                    HttpMethod.PUT,
                    "/api/v1/accounts/{id}/archive",
                    "/api/v1/accounts/" + ID + "/archive",
                    null,
                    "LEDGER_ADMIN",
                    200),
            new Endpoint(
                    HttpMethod.POST,
                    "/api/v1/transactions",
                    "/api/v1/transactions",
                    TRANSACTION_BODY,
                    "LEDGER_WRITE",
                    201),
            new Endpoint(
                    HttpMethod.GET,
                    "/api/v1/transactions/{id}",
                    "/api/v1/transactions/" + ID,
                    null,
                    "LEDGER_READ",
                    200),
            new Endpoint(HttpMethod.GET, "/api/v1/transactions", "/api/v1/transactions", null, "LEDGER_READ", 200),
            new Endpoint(
                    HttpMethod.POST,
                    "/api/v1/transactions/{id}/post",
                    "/api/v1/transactions/" + ID + "/post",
                    null,
                    "LEDGER_WRITE",
                    200),
            new Endpoint(
                    HttpMethod.POST,
                    "/api/v1/transactions/{id}/postings",
                    "/api/v1/transactions/" + ID + "/postings",
                    POSTING_BODY,
                    "LEDGER_WRITE",
                    201));

    private static final List<List<String>> CALLERS = List.of(
            List.of("LEDGER_READ"),
            List.of("LEDGER_WRITE"),
            List.of("LEDGER_ADMIN"),
            List.of("default-roles-settled", "offline_access", "uma_authorization"),
            List.of());

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @MockitoBean
    private AccountService accountService;

    @MockitoBean
    private TransactionService transactionService;

    @MockitoBean
    private LedgerService ledgerService;

    @BeforeEach
    public void stubPagedServices() {
        when(accountService.list(any(), any(), any(), any())).thenReturn(new PageImpl<>(List.of()));
        when(transactionService.list(any(), any(), any(), any(), any())).thenReturn(new PageImpl<>(List.of()));
    }

    static Stream<Endpoint> endpoints() {
        return ENDPOINTS.stream();
    }

    static Stream<Arguments> matrix() {
        return ENDPOINTS.stream()
                .flatMap(endpoint -> CALLERS.stream()
                        .map(authorities -> Arguments.of(
                                endpoint,
                                authorities,
                                authorities.contains(endpoint.authority()) ? endpoint.successStatus() : 403)));
    }

    @ParameterizedTest(name = "{0} with {1} returns {2}")
    @MethodSource("matrix")
    public void testEndpoint_withAuthorities_returnsExpectedStatus(
            Endpoint endpoint, List<String> authorities, int expectedStatus) throws Exception {
        ResultActions result = mockMvc.perform(requestFor(endpoint).with(jwtWith(authorities.toArray(String[]::new))))
                .andExpect(status().is(expectedStatus));

        if (expectedStatus == 403) {
            result.andExpect(jsonPath("$.error.errorCode").value("AUTH_002"));
        }
    }

    @ParameterizedTest(name = "{0} without a token returns 401")
    @MethodSource("endpoints")
    public void testEndpoint_withoutToken_returnsUnauthorized(Endpoint endpoint) throws Exception {
        mockMvc.perform(requestFor(endpoint))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.errorCode").value("AUTH_001"));
    }

    @Test
    public void testControllers_everyEndpoint_hasPreAuthorize() {
        List<String> unprotected = controllerHandlers().entrySet().stream()
                .filter(entry ->
                        !AnnotatedElementUtils.hasAnnotation(entry.getValue().getMethod(), PreAuthorize.class))
                .map(entry -> describe(entry.getKey()))
                .toList();

        assertThat(unprotected).isEmpty();
    }

    @Test
    public void testControllers_everyEndpoint_isInMatrix() {
        List<String> mapped =
                controllerHandlers().keySet().stream().map(this::describe).toList();
        List<String> covered = ENDPOINTS.stream()
                .map(endpoint -> endpoint.method().name() + " " + endpoint.pattern())
                .toList();

        assertThat(mapped).containsExactlyInAnyOrderElementsOf(covered);
    }

    private Map<RequestMappingInfo, HandlerMethod> controllerHandlers() {
        return handlerMapping.getHandlerMethods().entrySet().stream()
                .filter(entry ->
                        entry.getValue().getBeanType().getPackageName().startsWith("com.settled.backend.controllers"))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private String describe(RequestMappingInfo info) {
        String methods = info.getMethodsCondition().getMethods().stream()
                .map(Enum::name)
                .sorted()
                .collect(Collectors.joining(","));
        String patterns = info.getPathPatternsCondition().getPatternValues().stream()
                .sorted()
                .collect(Collectors.joining(","));
        return methods + " " + patterns;
    }

    private MockHttpServletRequestBuilder requestFor(Endpoint endpoint) {
        MockHttpServletRequestBuilder builder = request(endpoint.method(), endpoint.path());
        if (endpoint.body() != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(endpoint.body());
        }
        return builder;
    }

    record Endpoint(HttpMethod method, String pattern, String path, String body, String authority, int successStatus) {

        @Override
        public String toString() {
            return method + " " + pattern;
        }
    }
}
