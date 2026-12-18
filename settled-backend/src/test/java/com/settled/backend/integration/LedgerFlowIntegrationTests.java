package com.settled.backend.integration;

import com.jayway.jsonpath.JsonPath;
import com.settled.backend.configuration.JwtTestConfiguration;
import com.settled.backend.configuration.PostgresContainerTestConfiguration;
import com.settled.backend.configuration.TestJwtIssuer;
import com.settled.backend.repositories.AccountRepository;
import com.settled.backend.repositories.PostingRepository;
import com.settled.backend.repositories.TransactionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ActiveProfiles("test")
@Import({PostgresContainerTestConfiguration.class, JwtTestConfiguration.class})
public class LedgerFlowIntegrationTests {

    @Autowired
    private RestTestClient client;

    @Autowired
    private PostingRepository postingRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TestJwtIssuer issuer;

    @BeforeEach
    public void cleanDatabase() {
        postingRepository.deleteAllInBatch();
        transactionRepository.deleteAllInBatch();
        accountRepository.deleteAllInBatch();
    }

    @BeforeEach
    public void authenticate() {
        String token = issuer.token(
                "settled-api", Instant.now().plusSeconds(3600), List.of("LEDGER_READ", "LEDGER_WRITE", "LEDGER_ADMIN"));
        client = client.mutate()
                .defaultHeaders(headers -> headers.setBearerAuth(token))
                .build();
    }

    @Test
    public void testCreateAccount_returnsCreated() {
        client.post()
                .uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", "ACC001", "name", "Main Checking", "type", "CHECKING"))
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo("SUCCESS")
                .jsonPath("$.code")
                .isEqualTo(201)
                .jsonPath("$.data.code")
                .isEqualTo("ACC001")
                .jsonPath("$.data.status")
                .isEqualTo("ACTIVE")
                .jsonPath("$.data.id")
                .isNotEmpty();
    }

    @Test
    public void testPost_noPostings_isRejectedAndStaysDraft() {
        String transactionId = createTransaction();

        client.post()
                .uri("/api/v1/transactions/{id}/post", transactionId)
                .exchange()
                .expectStatus()
                .isEqualTo(422)
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo("ERROR")
                .jsonPath("$.error.errorCode")
                .isEqualTo("TXN_004");

        client.get()
                .uri("/api/v1/transactions/{id}", transactionId)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.data.status")
                .isEqualTo("DRAFT");
    }

    @Test
    public void testFullFlow_createPostAndRetrieve() {
        String checking = createAccount("CHK001", "CHECKING");
        String savings = createAccount("SAV001", "SAVINGS");
        String transactionId = createTransaction();

        addPosting(transactionId, checking, "100.50", "DEBIT");
        addPosting(transactionId, savings, "100.50", "CREDIT");

        client.post()
                .uri("/api/v1/transactions/{id}/post", transactionId)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.data.status")
                .isEqualTo("POSTED")
                .jsonPath("$.data.postings.length()")
                .isEqualTo(2)
                .jsonPath("$.data.postings[0].amount")
                .isEqualTo("100.5000");

        client.get()
                .uri("/api/v1/transactions/{id}", transactionId)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.data.status")
                .isEqualTo("POSTED")
                .jsonPath("$.data.postings.length()")
                .isEqualTo(2);

        client.get()
                .uri("/api/v1/transactions?status=POSTED")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.data.length()")
                .isEqualTo(1);
    }

    @Test
    public void testAddPosting_smallestAmount_isAccepted() {
        String checking = createAccount("CHK001", "CHECKING");
        String transactionId = createTransaction();

        client.post()
                .uri("/api/v1/transactions/{id}/postings", transactionId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("accountId", checking, "amount", "0.0001", "direction", "DEBIT"))
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody()
                .jsonPath("$.data.postings[0].amount")
                .isEqualTo("0.0001");
    }

    @Test
    public void testPost_unbalancedTransaction_isRejectedAndStaysDraft() {
        String checking = createAccount("CHK001", "CHECKING");
        String savings = createAccount("SAV001", "SAVINGS");
        String transactionId = createTransaction();
        addPosting(transactionId, checking, "100.00", "DEBIT");
        addPosting(transactionId, savings, "50.00", "CREDIT");

        client.post()
                .uri("/api/v1/transactions/{id}/post", transactionId)
                .exchange()
                .expectStatus()
                .isEqualTo(422)
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo("ERROR")
                .jsonPath("$.error.errorCode")
                .isEqualTo("POST_001");

        client.get()
                .uri("/api/v1/transactions/{id}", transactionId)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.data.status")
                .isEqualTo("DRAFT");
    }

    @Test
    public void testPost_alreadyPosted_isRejected() {
        String checking = createAccount("CHK001", "CHECKING");
        String savings = createAccount("SAV001", "SAVINGS");
        String transactionId = createBalancedTransaction(checking, savings);
        post(transactionId);

        client.post()
                .uri("/api/v1/transactions/{id}/post", transactionId)
                .exchange()
                .expectStatus()
                .isEqualTo(409)
                .expectBody()
                .jsonPath("$.error.errorCode")
                .isEqualTo("TXN_002");
    }

    @Test
    public void testAddPosting_toPostedTransaction_isRejected() {
        String checking = createAccount("CHK001", "CHECKING");
        String savings = createAccount("SAV001", "SAVINGS");
        String transactionId = createBalancedTransaction(checking, savings);
        post(transactionId);

        client.post()
                .uri("/api/v1/transactions/{id}/postings", transactionId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("accountId", checking, "amount", new BigDecimal("10.00"), "direction", "DEBIT"))
                .exchange()
                .expectStatus()
                .isEqualTo(409)
                .expectBody()
                .jsonPath("$.error.errorCode")
                .isEqualTo("TXN_002");
    }

    @Test
    public void testCreateAccount_duplicateCode_isRejected() {
        createAccount("CHK001", "CHECKING");

        client.post()
                .uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", "CHK001", "name", "Other", "type", "SAVINGS"))
                .exchange()
                .expectStatus()
                .isEqualTo(409)
                .expectBody()
                .jsonPath("$.error.errorCode")
                .isEqualTo("ACC_003")
                .jsonPath("$.error.field")
                .isEqualTo("code");
    }

    @Test
    public void testCreateTransaction_duplicateReference_isRejected() {
        createTransaction();

        client.post()
                .uri("/api/v1/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("reference", "TXN001", "postedAt", "2026-10-28T10:00:00.000Z"))
                .exchange()
                .expectStatus()
                .isEqualTo(409)
                .expectBody()
                .jsonPath("$.error.errorCode")
                .isEqualTo("TXN_003");
    }

    @Test
    public void testAddPosting_unknownAccount_isRejected() {
        String transactionId = createTransaction();

        client.post()
                .uri("/api/v1/transactions/{id}/postings", transactionId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "accountId",
                        UUID.randomUUID().toString(),
                        "amount",
                        new BigDecimal("10.00"),
                        "direction",
                        "DEBIT"))
                .exchange()
                .expectStatus()
                .isNotFound()
                .expectBody()
                .jsonPath("$.error.errorCode")
                .isEqualTo("ACC_001");
    }

    @Test
    public void testAddPosting_zeroAmount_failsValidation() {
        String checking = createAccount("CHK001", "CHECKING");
        String transactionId = createTransaction();

        client.post()
                .uri("/api/v1/transactions/{id}/postings", transactionId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("accountId", checking, "amount", new BigDecimal("0.00"), "direction", "DEBIT"))
                .exchange()
                .expectStatus()
                .isBadRequest()
                .expectBody()
                .jsonPath("$.error.errorCode")
                .isEqualTo("VAL_001")
                .jsonPath("$.error.violations[0].field")
                .isEqualTo("amount");
    }

    @Test
    public void testAddPosting_acceptsAmountAsString_andReturnsItAsString() {
        String checking = createAccount("CHK001", "CHECKING");
        String transactionId = createTransaction();

        client.post()
                .uri("/api/v1/transactions/{id}/postings", transactionId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("accountId", checking, "amount", "100.50", "direction", "DEBIT"))
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody()
                .jsonPath("$.data.postings[0].amount")
                .isEqualTo("100.5000");
    }

    @Test
    public void testCreateAccount_invalidEnumValue_returnsMalformedRequest() {
        client.post()
                .uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", "ACC001", "name", "Main Checking", "type", "FOO"))
                .exchange()
                .expectStatus()
                .isBadRequest()
                .expectBody()
                .jsonPath("$.error.errorCode")
                .isEqualTo("VAL_002");
    }

    @Test
    public void testCreateAccount_brokenJson_returnsMalformedRequest() {
        client.post()
                .uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"code\":")
                .exchange()
                .expectStatus()
                .isBadRequest()
                .expectBody()
                .jsonPath("$.error.errorCode")
                .isEqualTo("VAL_002");
    }

    @Test
    public void testGetAccount_nonUuidId_returnsInvalidParameter() {
        client.get()
                .uri("/api/v1/accounts/{id}", "not-a-uuid")
                .exchange()
                .expectStatus()
                .isBadRequest()
                .expectBody()
                .jsonPath("$.error.errorCode")
                .isEqualTo("VAL_003")
                .jsonPath("$.error.field")
                .isEqualTo("id");
    }

    @Test
    public void testListTransactions_invalidStatus_returnsInvalidParameter() {
        client.get()
                .uri("/api/v1/transactions?status=BOGUS")
                .exchange()
                .expectStatus()
                .isBadRequest()
                .expectBody()
                .jsonPath("$.error.errorCode")
                .isEqualTo("VAL_003")
                .jsonPath("$.error.field")
                .isEqualTo("status");
    }

    @Test
    public void testAddPosting_toArchivedAccount_isRejected() {
        String checking = createAccount("CHK001", "CHECKING");
        String transactionId = createTransaction();

        client.put()
                .uri("/api/v1/accounts/{id}/archive", checking)
                .exchange()
                .expectStatus()
                .isOk();

        client.post()
                .uri("/api/v1/transactions/{id}/postings", transactionId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("accountId", checking, "amount", new BigDecimal("10.00"), "direction", "DEBIT"))
                .exchange()
                .expectStatus()
                .isEqualTo(409)
                .expectBody()
                .jsonPath("$.error.errorCode")
                .isEqualTo("ACC_002");
    }

    @Test
    public void testPost_concurrentRequests_onlyOneSucceeds() throws Exception {
        String checking = createAccount("CHK001", "CHECKING");
        String savings = createAccount("SAV001", "SAVINGS");
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            for (int round = 0; round < 20; round++) {
                postingRepository.deleteAllInBatch();
                transactionRepository.deleteAllInBatch();
                String transactionId = createBalancedTransaction(checking, savings);

                CyclicBarrier barrier = new CyclicBarrier(2);
                Callable<Integer> postRequest = () -> {
                    barrier.await();
                    return client.post()
                            .uri("/api/v1/transactions/{id}/post", transactionId)
                            .exchange()
                            .expectBody(String.class)
                            .returnResult()
                            .getStatus()
                            .value();
                };

                Future<Integer> first = executor.submit(postRequest);
                Future<Integer> second = executor.submit(postRequest);

                Assertions.assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                        .containsExactlyInAnyOrder(200, 409);
            }
        } finally {
            executor.shutdown();
        }
    }

    @Test
    public void testAddPosting_tooManyDecimalPlaces_failsValidation() {
        String checking = createAccount("CHK001", "CHECKING");
        String transactionId = createTransaction();

        client.post()
                .uri("/api/v1/transactions/{id}/postings", transactionId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("accountId", checking, "amount", "100.12345", "direction", "DEBIT"))
                .exchange()
                .expectStatus()
                .isBadRequest()
                .expectBody()
                .jsonPath("$.error.errorCode")
                .isEqualTo("VAL_001")
                .jsonPath("$.error.violations[0].field")
                .isEqualTo("amount");
    }

    @Test
    public void testGetTransaction_returnsItsPostings() {
        String checking = createAccount("CHK001", "CHECKING");
        String savings = createAccount("SAV001", "SAVINGS");
        String transactionId = createBalancedTransaction(checking, savings);

        client.get()
                .uri("/api/v1/transactions/{id}", transactionId)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.data.postings.length()")
                .isEqualTo(2)
                .jsonPath("$.data.postings[0].amount")
                .isEqualTo("100.0000")
                .jsonPath("$.data.postings[1].amount")
                .isEqualTo("100.0000");
    }

    @Test
    public void testGetTransaction_postingsCarryAccountCodeAndName() {
        String checking = createAccount("CHK001", "CHECKING");
        String savings = createAccount("SAV001", "SAVINGS");
        String transactionId = createBalancedTransaction(checking, savings);

        client.get()
                .uri("/api/v1/transactions/{id}", transactionId)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.data.postings[?(@.accountCode == 'CHK001')].accountName")
                .isEqualTo(List.of("CHK001"))
                .jsonPath("$.data.postings[?(@.accountCode == 'SAV001')].accountName")
                .isEqualTo(List.of("SAV001"));
    }

    @Test
    public void testListAccounts_paginatesWithStableOrder() {
        for (int i = 1; i <= 5; i++) {
            createAccount(String.format("ACC%03d", i), "CHECKING");
        }

        client.get()
                .uri("/api/v1/accounts?size=2&page=0")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.data[*].code")
                .isEqualTo(List.of("ACC001", "ACC002"))
                .jsonPath("$.paginationInfo.totalElements")
                .isEqualTo(5)
                .jsonPath("$.paginationInfo.totalPages")
                .isEqualTo(3)
                .jsonPath("$.paginationInfo.page")
                .isEqualTo(0)
                .jsonPath("$.paginationInfo.pageSize")
                .isEqualTo(2);

        client.get()
                .uri("/api/v1/accounts?size=2&page=1")
                .exchange()
                .expectBody()
                .jsonPath("$.data[*].code")
                .isEqualTo(List.of("ACC003", "ACC004"));

        client.get()
                .uri("/api/v1/accounts?size=2&page=2")
                .exchange()
                .expectBody()
                .jsonPath("$.data[*].code")
                .isEqualTo(List.of("ACC005"));
    }

    @Test
    public void testListAccounts_sortsByRequestedField() {
        createAccount("ACC001", "CHECKING");
        createAccount("ACC002", "CHECKING");

        client.get()
                .uri("/api/v1/accounts?sort=code,desc")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.data[*].code")
                .isEqualTo(List.of("ACC002", "ACC001"));
    }

    @Test
    public void testListAccounts_filtersCombine() {
        createAccount("CHK001", "CHECKING");
        String chk002 = createAccount("CHK002", "SAVINGS");
        createAccount("SAV001", "SAVINGS");

        client.put()
                .uri("/api/v1/accounts/{id}/archive", chk002)
                .exchange()
                .expectStatus()
                .isOk();

        assertCodes("?type=SAVINGS", List.of("CHK002", "SAV001"));
        assertCodes("?type=SAVINGS&status=ACTIVE", List.of("SAV001"));
        assertCodes("?code=CHK", List.of("CHK001", "CHK002"));
        assertCodes("?code=CHK&type=SAVINGS&status=ARCHIVED", List.of("CHK002"));
    }

    @Test
    public void testListTransactions_paginatesNewestFirstWithStableOrder() {
        for (int i = 1; i <= 5; i++) {
            createTransaction("TXN00" + i, "2026-11-0" + i + "T00:00:00.000Z");
        }

        client.get()
                .uri("/api/v1/transactions?size=2&page=0")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.data[*].reference")
                .isEqualTo(List.of("TXN005", "TXN004"))
                .jsonPath("$.paginationInfo.totalElements")
                .isEqualTo(5)
                .jsonPath("$.paginationInfo.totalPages")
                .isEqualTo(3);

        assertReferences("?size=2&page=1", List.of("TXN003", "TXN002"));
        assertReferences("?size=2&page=2", List.of("TXN001"));
    }

    @Test
    public void testListTransactions_sortsByRequestedField() {
        createTransaction("TXN001", "2026-11-01T00:00:00.000Z");
        createTransaction("TXN002", "2026-11-02T00:00:00.000Z");

        assertReferences("?sort=reference,asc", List.of("TXN001", "TXN002"));
    }

    @Test
    public void testListTransactions_statusFilterSeparatesPostedFromDraft() {
        String checking = createAccount("CHK001", "CHECKING");
        String savings = createAccount("SAV001", "SAVINGS");
        String posted = createBalancedTransaction(checking, savings); // reference TXN001
        post(posted);
        createTransaction("TXN-DRAFT", "2026-11-01T00:00:00.000Z");

        assertReferences("?status=POSTED", List.of("TXN001"));
        assertReferences("?status=DRAFT", List.of("TXN-DRAFT"));
    }

    @Test
    public void testListTransactions_filtersCombine() {
        createTransaction("TXN-A1", "2026-11-01T00:00:00.000Z");
        createTransaction("TXN-A2", "2026-11-10T00:00:00.000Z");
        createTransaction("TXN-B1", "2026-11-20T00:00:00.000Z");

        // date range is inclusive at both ends; results are newest first
        assertReferences(
                "?postedFrom=2026-11-05T00:00:00.000Z&postedTo=2026-11-20T00:00:00.000Z", List.of("TXN-B1", "TXN-A2"));
        assertReferences("?reference=TXN-A", List.of("TXN-A2", "TXN-A1"));
        assertReferences("?reference=TXN-A&postedFrom=2026-11-05T00:00:00.000Z", List.of("TXN-A2"));
        assertReferences("?status=DRAFT", List.of("TXN-B1", "TXN-A2", "TXN-A1"));
        assertReferences("?status=POSTED", List.of());
    }

    @Test
    public void testListTransactions_referencePrefixTreatsWildcardsAsLiterals() {
        createTransaction("TXN-A1", "2026-11-01T00:00:00.000Z");

        assertReferences("?reference=TXN_", List.of()); // '_' must not match '-'
        assertReferences("?reference=%25", List.of()); // '%' must not match everything
    }

    private String createTransaction(String reference, String postedAt) {
        Map<?, ?> body = client.post()
                .uri("/api/v1/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("reference", reference, "description", "test", "postedAt", postedAt))
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody(Map.class)
                .returnResult()
                .getResponseBody();
        return (String) ((Map<?, ?>) body.get("data")).get("id");
    }

    private void assertReferences(String query, List<String> expected) {
        var body = client.get()
                .uri("/api/v1/transactions" + query)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody();
        if (expected.isEmpty()) {
            body.jsonPath("$.data.length()").isEqualTo(0);
        } else {
            body.jsonPath("$.data[*].reference").isEqualTo(expected);
        }
    }

    @Test
    public void testListAccounts_codePrefixTreatsPercentAsLiteral() {
        createAccount("CHK001", "CHECKING");

        assertCodes("?code=%25", List.of());
    }

    private void assertCodes(String query, List<String> expected) {
        client.get()
                .uri("/api/v1/accounts" + query)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.data[*].code")
                .isEqualTo(expected);
    }

    private String createBalancedTransaction(String debitAccountId, String creditAccountId) {
        String transactionId = createTransaction();
        addPosting(transactionId, debitAccountId, "100.00", "DEBIT");
        addPosting(transactionId, creditAccountId, "100.00", "CREDIT");
        return transactionId;
    }

    private void post(String transactionId) {
        client.post()
                .uri("/api/v1/transactions/{id}/post", transactionId)
                .exchange()
                .expectStatus()
                .isOk();
    }

    private String createAccount(String code, String type) {
        String body = client.post()
                .uri("/api/v1/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", code, "name", code, "type", type))
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();
        return JsonPath.read(body, "$.data.id");
    }

    private String createTransaction() {
        String body = client.post()
                .uri("/api/v1/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("reference", "TXN001", "description", "Test", "postedAt", "2026-10-28T10:00:00.000Z"))
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();
        return JsonPath.read(body, "$.data.id");
    }

    private void addPosting(String transactionId, String accountId, String amount, String direction) {
        client.post()
                .uri("/api/v1/transactions/{id}/postings", transactionId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("accountId", accountId, "amount", new BigDecimal(amount), "direction", direction))
                .exchange()
                .expectStatus()
                .isCreated();
    }
}
