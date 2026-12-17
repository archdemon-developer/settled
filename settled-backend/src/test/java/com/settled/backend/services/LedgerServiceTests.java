package com.settled.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.settled.backend.configuration.LogCaptor;
import com.settled.backend.enums.AccountStatus;
import com.settled.backend.enums.ErrorCode;
import com.settled.backend.enums.PostingDirection;
import com.settled.backend.enums.TransactionStatus;
import com.settled.backend.exceptions.InvalidPostingException;
import com.settled.backend.exceptions.ResourceNotFoundException;
import com.settled.backend.models.entities.Account;
import com.settled.backend.models.entities.Posting;
import com.settled.backend.models.entities.Transaction;
import com.settled.backend.models.requests.CreatePostingRequest;
import com.settled.backend.models.responses.TransactionDetailResponse;
import com.settled.backend.repositories.AccountRepository;
import com.settled.backend.repositories.PostingRepository;
import com.settled.backend.repositories.TransactionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class LedgerServiceTests {

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private PostingRepository postingRepository;

    @Mock
    private AccountRepository accountRepository;

    @InjectMocks
    private LedgerService ledgerService;

    @Test
    void testAddPosting_Success() {
        UUID txnId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.DRAFT)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();

        Account account = Account.builder().id(accountId).code("ACC001").build();

        CreatePostingRequest request = CreatePostingRequest.builder()
                .accountId(accountId)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .build();

        Posting savedPosting = Posting.builder()
                .id(UUID.randomUUID())
                .transaction(transaction)
                .account(account)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .createdAt(Instant.now())
                .build();

        when(transactionRepository.findByIdForUpdate(txnId)).thenReturn(Optional.of(transaction));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));
        when(postingRepository.save(any(Posting.class))).thenReturn(savedPosting);
        when(postingRepository.findByTransactionId(txnId)).thenReturn(List.of(savedPosting));

        TransactionDetailResponse response = ledgerService.addPosting(txnId, request);

        assertNotNull(response);
        assertEquals(txnId, response.getId());
        assertEquals("TXN001", response.getReference());
        assertEquals(TransactionStatus.DRAFT, response.getStatus());
        assertEquals(1, response.getPostings().size());
        assertEquals(new BigDecimal("100.0000"), response.getPostings().get(0).getAmount());

        verify(transactionRepository, times(1)).findByIdForUpdate(txnId);
        verify(accountRepository, times(1)).findById(accountId);
        verify(postingRepository, times(1)).save(any(Posting.class));
        verify(postingRepository, times(1)).findByTransactionId(txnId);
    }

    @Test
    void testAddPosting_AccountArchived() {
        UUID txnId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.DRAFT)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();

        Account account = Account.builder()
                .id(accountId)
                .code("ACC001")
                .status(AccountStatus.ARCHIVED)
                .build();

        CreatePostingRequest request = CreatePostingRequest.builder()
                .accountId(accountId)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .build();

        when(transactionRepository.findByIdForUpdate(txnId)).thenReturn(Optional.of(transaction));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));

        InvalidPostingException ex =
                assertThrows(InvalidPostingException.class, () -> ledgerService.addPosting(txnId, request));

        assertEquals(ErrorCode.ACCOUNT_ARCHIVED, ex.getErrorCode());

        verify(accountRepository, times(1)).findById(accountId);
        verify(postingRepository, never()).save(any());
    }

    @Test
    void testAddPosting_TransactionNotFound() {
        UUID txnId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        CreatePostingRequest request = CreatePostingRequest.builder()
                .accountId(accountId)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .build();

        when(transactionRepository.findByIdForUpdate(txnId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> ledgerService.addPosting(txnId, request));

        verify(transactionRepository, times(1)).findByIdForUpdate(txnId);
        verify(accountRepository, never()).findById(any());
        verify(postingRepository, never()).save(any());
    }

    @Test
    void testAddPosting_TransactionNotInDraftState() {
        UUID txnId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.POSTED)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();

        CreatePostingRequest request = CreatePostingRequest.builder()
                .accountId(accountId)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .build();

        when(transactionRepository.findByIdForUpdate(txnId)).thenReturn(Optional.of(transaction));

        assertThrows(InvalidPostingException.class, () -> ledgerService.addPosting(txnId, request));

        verify(transactionRepository, times(1)).findByIdForUpdate(txnId);
        verify(accountRepository, never()).findById(any());
        verify(postingRepository, never()).save(any());
    }

    @Test
    void testAddPosting_AccountNotFound() {
        UUID txnId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.DRAFT)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();

        CreatePostingRequest request = CreatePostingRequest.builder()
                .accountId(accountId)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .build();

        when(transactionRepository.findByIdForUpdate(txnId)).thenReturn(Optional.of(transaction));
        when(accountRepository.findById(accountId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> ledgerService.addPosting(txnId, request));

        verify(transactionRepository, times(1)).findByIdForUpdate(txnId);
        verify(accountRepository, times(1)).findById(accountId);
        verify(postingRepository, never()).save(any());
    }

    @Test
    void shouldLogOnlyIdsWhenPostingAdded() {
        UUID txnId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID postingId = UUID.randomUUID();

        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.DRAFT)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();
        Account account = Account.builder().id(accountId).code("ACC001").build();
        CreatePostingRequest request = CreatePostingRequest.builder()
                .accountId(accountId)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .build();
        Posting savedPosting = Posting.builder()
                .id(postingId)
                .transaction(transaction)
                .account(account)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .createdAt(Instant.now())
                .build();
        when(transactionRepository.findByIdForUpdate(txnId)).thenReturn(Optional.of(transaction));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));
        when(postingRepository.save(any(Posting.class))).thenReturn(savedPosting);
        when(postingRepository.findByTransactionId(txnId)).thenReturn(List.of(savedPosting));

        try (LogCaptor logs = LogCaptor.of(LedgerService.class)) {
            ledgerService.addPosting(txnId, request);

            assertThat(logs.events()).hasSize(1);
            ILoggingEvent event = logs.eventAt(Level.DEBUG);
            assertThat(event.getFormattedMessage()).isEqualTo("Posting added");
            assertThat(LogCaptor.keyValues(event)).containsOnlyKeys("transactionId", "postingId", "accountId");
            assertThat(LogCaptor.keyValues(event).get("transactionId")).isEqualTo(txnId);
            assertThat(LogCaptor.keyValues(event).get("postingId")).isEqualTo(postingId);
            assertThat(LogCaptor.keyValues(event).get("accountId")).isEqualTo(accountId);
        }
    }

    @Test
    void shouldLogNothingWhenPostingIsRejected() {
        UUID txnId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.DRAFT)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();
        Account account = Account.builder()
                .id(accountId)
                .code("ACC001")
                .status(AccountStatus.ARCHIVED)
                .build();
        CreatePostingRequest request = CreatePostingRequest.builder()
                .accountId(accountId)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .build();
        when(transactionRepository.findByIdForUpdate(txnId)).thenReturn(Optional.of(transaction));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));

        try (LogCaptor logs = LogCaptor.of(LedgerService.class)) {
            assertThrows(InvalidPostingException.class, () -> ledgerService.addPosting(txnId, request));

            assertThat(logs.events()).isEmpty();
        }
    }
}
