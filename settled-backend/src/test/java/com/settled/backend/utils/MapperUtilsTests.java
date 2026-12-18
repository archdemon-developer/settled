package com.settled.backend.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.settled.backend.enums.AccountStatus;
import com.settled.backend.enums.AccountType;
import com.settled.backend.enums.PostingDirection;
import com.settled.backend.enums.TransactionStatus;
import com.settled.backend.models.entities.Account;
import com.settled.backend.models.entities.Posting;
import com.settled.backend.models.entities.Transaction;
import com.settled.backend.models.responses.AccountResponse;
import com.settled.backend.models.responses.PostingResponse;
import com.settled.backend.models.responses.TransactionDetailResponse;
import com.settled.backend.models.responses.TransactionResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

public class MapperUtilsTests {

    @Test
    void shouldMapAccountToAccountResponse() {
        Instant now = Instant.now();
        Account account = Account.builder()
                .id(UUID.randomUUID())
                .code("ACC001")
                .name("Cash")
                .type(AccountType.CHECKING)
                .status(AccountStatus.ACTIVE)
                .createdAt(now)
                .updatedAt(null)
                .build();

        AccountResponse response = MapperUtil.toAccountResponse(account);

        assertNotNull(response);
        assertEquals(account.getId(), response.getId());
        assertEquals(account.getCode(), response.getCode());
        assertEquals(account.getName(), response.getName());
        assertEquals(account.getType(), response.getType());
        assertEquals(account.getStatus(), response.getStatus());
        assertEquals(account.getCreatedAt(), response.getCreatedAt());
        assertNull(response.getUpdatedAt());
    }

    @Test
    void shouldMapNullAccountToNullAccountResponse() {
        AccountResponse response = MapperUtil.toAccountResponse(null);
        assertNull(response);
    }

    @Test
    public void testToTransactionResponse_AllFieldsMapped() {
        UUID txnId = UUID.randomUUID();
        Instant now = Instant.now();

        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .description("Test Transaction")
                .status(TransactionStatus.DRAFT)
                .postedAt(now)
                .createdAt(now)
                .updatedAt(now)
                .build();

        TransactionResponse response = MapperUtil.toTransactionResponse(transaction);

        assertNotNull(response);
        assertEquals(txnId, response.getId());
        assertEquals("TXN001", response.getReference());
        assertEquals("Test Transaction", response.getDescription());
        assertEquals(TransactionStatus.DRAFT, response.getStatus());
        assertEquals(now, response.getPostedAt());
        assertEquals(now, response.getCreatedAt());
        assertEquals(now, response.getUpdatedAt());
    }

    @Test
    public void testToTransactionResponse_NullTransaction() {
        TransactionResponse response = MapperUtil.toTransactionResponse(null);
        assertNull(response);
    }

    @Test
    public void testToPostingResponse_AllFieldsMapped() {
        UUID postingId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        Instant now = Instant.now();

        Account account = Account.builder()
                .id(accountId)
                .code("ACC001")
                .name("Main Checking")
                .build();

        Posting posting = Posting.builder()
                .id(postingId)
                .account(account)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .createdAt(now)
                .build();

        PostingResponse response = MapperUtil.toPostingResponse(posting);

        assertNotNull(response);
        assertEquals(postingId, response.getId());
        assertEquals(accountId, response.getAccountId());
        assertEquals("ACC001", response.getAccountCode());
        assertEquals("Main Checking", response.getAccountName());
        assertEquals(new BigDecimal("100.0000"), response.getAmount());
        assertEquals(PostingDirection.DEBIT, response.getDirection());
        assertEquals(now, response.getCreatedAt());
    }

    @Test
    public void testToPostingResponse_NullPosting() {
        PostingResponse response = MapperUtil.toPostingResponse(null);
        assertNull(response);
    }

    @Test
    public void testToPostingResponseList() {
        UUID postingId1 = UUID.randomUUID();
        UUID postingId2 = UUID.randomUUID();
        UUID accountId1 = UUID.randomUUID();
        UUID accountId2 = UUID.randomUUID();
        Instant now = Instant.now();

        Account account1 = Account.builder()
                .id(accountId1)
                .code("ACC001")
                .name("Main Checking")
                .build();
        Account account2 = Account.builder()
                .id(accountId2)
                .code("ACC002")
                .name("Savings Account")
                .build();

        Posting posting1 = Posting.builder()
                .id(postingId1)
                .account(account1)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .createdAt(now)
                .build();

        Posting posting2 = Posting.builder()
                .id(postingId2)
                .account(account2)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.CREDIT)
                .createdAt(now)
                .build();

        List<PostingResponse> responses = MapperUtil.toPostingResponseList(List.of(posting1, posting2));

        assertNotNull(responses);
        assertEquals(2, responses.size());
        assertEquals(postingId1, responses.get(0).getId());
        assertEquals(postingId2, responses.get(1).getId());
    }

    @Test
    public void testToTransactionDetailResponse_AllFieldsMapped() {
        UUID txnId = UUID.randomUUID();
        UUID postingId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        Instant now = Instant.now();

        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .description("Test Transaction")
                .status(TransactionStatus.DRAFT)
                .postedAt(now)
                .createdAt(now)
                .updatedAt(null)
                .build();

        Account account = Account.builder()
                .id(accountId)
                .code("ACC001")
                .name("Main Checking")
                .build();

        Posting posting = Posting.builder()
                .id(postingId)
                .account(account)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .createdAt(now)
                .build();

        TransactionDetailResponse response = MapperUtil.toTransactionDetailResponse(transaction, List.of(posting));

        assertNotNull(response);
        assertEquals(txnId, response.getId());
        assertEquals("TXN001", response.getReference());
        assertEquals("Test Transaction", response.getDescription());
        assertEquals(TransactionStatus.DRAFT, response.getStatus());
        assertEquals(1, response.getPostings().size());
        assertEquals(postingId, response.getPostings().get(0).getId());
    }

    @Test
    public void testToTransactionDetailResponse_NullTransaction() {
        TransactionDetailResponse response = MapperUtil.toTransactionDetailResponse(null, List.of());
        assertNull(response);
    }
}
