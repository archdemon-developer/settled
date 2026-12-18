package com.settled.backend.integration;

import com.settled.backend.configuration.JwtTestConfiguration;
import com.settled.backend.configuration.PostgresContainerTestConfiguration;
import java.math.BigDecimal;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
@Import({PostgresContainerTestConfiguration.class, JwtTestConfiguration.class})
public class SchemaConstraintIntegrationTests {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID accountId;
    private UUID transactionId;

    @BeforeEach
    public void seedParentRows() {
        jdbcTemplate.update("DELETE FROM postings");
        jdbcTemplate.update("DELETE FROM transactions");
        jdbcTemplate.update("DELETE FROM accounts");

        accountId = UUID.randomUUID();
        transactionId = UUID.randomUUID();

        jdbcTemplate.update(
                "INSERT INTO accounts (id, code, name, type) VALUES (?, ?, ?, ?)",
                accountId,
                "CHK001",
                "Checking",
                "ASSET");
        jdbcTemplate.update(
                "INSERT INTO transactions (id, reference, posted_at) VALUES (?, ?, now())",
                transactionId,
                "TXN-SCHEMA-001");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.0000", "-0.0001", "-100"})
    public void testInsertPosting_withNonPositiveAmount_isRejectedByDatabase(String amount) {
        Assertions.assertThatThrownBy(() -> insertPosting(new BigDecimal(amount)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_postings_amount_positive");
    }

    @Test
    public void testInsertPosting_withSmallestPositiveAmount_isAccepted() {
        insertPosting(new BigDecimal("0.0001"));

        Integer count = jdbcTemplate.queryForObject("SELECT count(*) FROM postings", Integer.class);

        Assertions.assertThat(count).isEqualTo(1);
    }

    private void insertPosting(BigDecimal amount) {
        jdbcTemplate.update(
                "INSERT INTO postings (transaction_id, account_id, amount, direction) VALUES (?, ?, ?, 'DEBIT')",
                transactionId,
                accountId,
                amount);
    }
}
