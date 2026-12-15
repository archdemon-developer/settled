package com.settled.backend.configuration;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

public class TestAuthorities {

    private TestAuthorities() {}

    public static RequestPostProcessor jwtWith(String... authorities) {
        return jwt().authorities(AuthorityUtils.createAuthorityList(authorities));
    }

    public static RequestPostProcessor allRoles() {
        return jwtWith("LEDGER_READ", "LEDGER_WRITE", "LEDGER_ADMIN");
    }
}
