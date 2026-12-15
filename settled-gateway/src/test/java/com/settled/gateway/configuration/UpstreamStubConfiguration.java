package com.settled.gateway.configuration;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

@TestConfiguration(proxyBeanMethods = false)
public class UpstreamStubConfiguration {

    @Bean(destroyMethod = "close")
    UpstreamStub upstreamStub() throws IOException {
        return new UpstreamStub();
    }

    @Bean
    DynamicPropertyRegistrar ledgerUrl(UpstreamStub upstream) {
        return registry -> registry.add("settled.gateway.ledger-url", upstream::url);
    }

    public static class UpstreamStub implements AutoCloseable {

        public static final String UNAUTHORIZED_PATH = "/api/v1/stub/unauthorized";
        public static final String SLOW_PATH = "/api/v1/stub/slow";
        public static final String CHALLENGE =
                "Bearer resource_metadata=\"http://ledger/.well-known/oauth-protected-resource\"";

        private final HttpServer server;
        private final CountDownLatch released = new CountDownLatch(1);
        private final AtomicReference<Headers> lastHeaders = new AtomicReference<>(new Headers());

        UpstreamStub() throws IOException {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                lastHeaders.set(exchange.getRequestHeaders());
                String path = exchange.getRequestURI().getPath();
                if (UNAUTHORIZED_PATH.equals(path)) {
                    respond(
                            exchange,
                            401,
                            "{\"status\":\"ERROR\",\"code\":401,\"error\":{\"errorCode\":\"AUTH_001\",\"message\":\"Authentication required\"}}",
                            CHALLENGE);
                } else if (SLOW_PATH.equals(path)) {
                    holdUntilClosed();
                    exchange.close();
                } else {
                    respond(exchange, 200, "{\"ok\":true}", null);
                }
            });
            server.start();
        }

        public String url() {
            return "http://localhost:" + server.getAddress().getPort();
        }

        public String lastHeader(String name) {
            return lastHeaders.get().getFirst(name);
        }

        public List<String> lastHeaderValues(String name) {
            List<String> values = lastHeaders.get().get(name);
            return values == null ? List.of() : values;
        }

        @Override
        public void close() {
            released.countDown();
            server.stop(0);
        }

        private void holdUntilClosed() {
            try {
                released.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        private static void respond(HttpExchange exchange, int status, String json, String challenge)
                throws IOException {
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            if (challenge != null) {
                exchange.getResponseHeaders().add("WWW-Authenticate", challenge);
            }
            exchange.sendResponseHeaders(status, body.length);
            try (var out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
    }
}
