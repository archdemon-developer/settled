package com.settled.backend.configuration;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

@TestConfiguration(proxyBeanMethods = false)
public class JwtTestConfiguration {

    @Bean
    TestJwtIssuer testJwtIssuer() {
        return new TestJwtIssuer();
    }

    @Bean(destroyMethod = "close")
    JwksStubServer jwksStubServer(TestJwtIssuer issuer) throws IOException {
        return new JwksStubServer(issuer.jwks());
    }

    @Bean
    DynamicPropertyRegistrar jwksProperties(JwksStubServer server) {
        return registry -> registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", server::url);
    }

    static class JwksStubServer implements AutoCloseable {

        private final HttpServer server;

        JwksStubServer(String jwks) throws IOException {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/jwks", exchange -> {
                byte[] body = jwks.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var out = exchange.getResponseBody()) {
                    out.write(body);
                }
            });
            server.start();
        }

        String url() {
            return "http://localhost:" + server.getAddress().getPort() + "/jwks";
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
