package com.settled.backend.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.settled.backend.enums.ErrorCode;
import com.settled.backend.enums.PostingDirection;
import com.settled.backend.enums.TransactionStatus;
import com.settled.backend.exceptions.DuplicateResourceException;
import com.settled.backend.exceptions.InvalidPostingException;
import com.settled.backend.exceptions.ResourceNotFoundException;
import com.settled.backend.models.entities.Account;
import com.settled.backend.models.entities.Posting;
import com.settled.backend.models.entities.Transaction;
import com.settled.backend.models.requests.CreateTransactionRequest;
import com.settled.backend.models.responses.TransactionDetailResponse;
import com.settled.backend.models.responses.TransactionResponse;
import com.settled.backend.repositories.PostingRepository;
import com.settled.backend.repositories.TransactionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

@ExtendWith(MockitoExtension.class)
public class TransactionServiceTests {

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private PostingRepository postingRepository;

    @InjectMocks
    private TransactionService transactionService;

    private final Logger serviceLogger = (Logger) LoggerFactory.getLogger(TransactionService.class);
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    public void attachAppender() {
        appender = new ListAppender<>();
        appender.start();
        serviceLogger.addAppender(appender);
    }

    @AfterEach
    public void detachAppender() {
        serviceLogger.detachAppender(appender);
    }

    @Test
    public void testCreateTransaction_logsOnlyTheTransactionId() {
        UUID txnId = UUID.randomUUID();
        CreateTransactionRequest request = CreateTransactionRequest.builder()
                .reference("SECRET-REF-1")
                .description("Secret description")
                .postedAt(Instant.now())
                .build();
        Transaction saved = Transaction.builder()
                .id(txnId)
                .reference("SECRET-REF-1")
                .description("Secret description")
                .postedAt(Instant.now())
                .status(TransactionStatus.DRAFT)
                .createdAt(Instant.now())
                .build();
        when(transactionRepository.findByReference("SECRET-REF-1")).thenReturn(Optional.empty());
        when(transactionRepository.save(any(Transaction.class))).thenReturn(saved);

        transactionService.create(request);

        assertEquals(1, appender.list.size());
        ILoggingEvent event = appender.list.get(0);
        assertEquals("Transaction created", event.getFormattedMessage());
        assertEquals(Set.of("transactionId"), keyValues(event).keySet());
        assertEquals(txnId, keyValues(event).get("transactionId"));
    }

    @Test
    public void testMarkAsPosted_logsOnlyTheIdAndPostingCount() {
        UUID txnId = UUID.randomUUID();
        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.DRAFT)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();
        Posting debit = Posting.builder()
                .id(UUID.randomUUID())
                .transaction(transaction)
                .account(Account.builder().id(UUID.randomUUID()).build())
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .createdAt(Instant.now())
                .build();
        Posting credit = Posting.builder()
                .id(UUID.randomUUID())
                .transaction(transaction)
                .account(Account.builder().id(UUID.randomUUID()).build())
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.CREDIT)
                .createdAt(Instant.now())
                .build();
        when(transactionRepository.findByIdForUpdate(txnId)).thenReturn(Optional.of(transaction));
        when(postingRepository.findByTransactionId(txnId)).thenReturn(List.of(debit, credit));
        when(transactionRepository.save(any(Transaction.class))).thenReturn(transaction);

        transactionService.markAsPosted(txnId);

        assertEquals(1, appender.list.size());
        ILoggingEvent event = appender.list.get(0);
        assertEquals("Transaction posted", event.getFormattedMessage());
        assertEquals(Set.of("transactionId", "postingCount"), keyValues(event).keySet());
        assertEquals(txnId, keyValues(event).get("transactionId"));
        assertEquals(2, keyValues(event).get("postingCount"));
    }

    @Test
    public void testMarkAsPosted_logsNothingWhenPostingIsRejected() {
        UUID txnId = UUID.randomUUID();
        Transaction alreadyPosted = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.POSTED)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();
        when(transactionRepository.findByIdForUpdate(txnId)).thenReturn(Optional.of(alreadyPosted));

        assertThrows(InvalidPostingException.class, () -> transactionService.markAsPosted(txnId));

        assertTrue(appender.list.isEmpty());
    }

    @Test
    public void testCreateTransaction_duplicateReference() {
        Transaction transaction = Transaction.builder()
                .reference("TXN123")
                .description("Test Transaction")
                .postedAt(Instant.now())
                .build();

        CreateTransactionRequest request = CreateTransactionRequest.builder()
                .reference("TXN123")
                .description("Test Transaction")
                .postedAt(Instant.now())
                .build();

        when(transactionRepository.findByReference("TXN123")).thenReturn(Optional.of(transaction));

        assertThrows(DuplicateResourceException.class, () -> transactionService.create(request));
        verify(transactionRepository, times(1)).findByReference("TXN123");
    }

    @Test
    public void testCreateTransaction_savesSucessfully() {
        Instant now = Instant.now();
        UUID txnId = UUID.randomUUID();

        CreateTransactionRequest request = CreateTransactionRequest.builder()
                .reference("TXN123")
                .description("Test Transaction")
                .postedAt(now)
                .build();

        when(transactionRepository.findByReference("TXN123")).thenReturn(Optional.empty());

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);

        Transaction savedTransaction = Transaction.builder()
                .id(txnId)
                .reference("TXN123")
                .description("Test Transaction")
                .postedAt(now)
                .status(TransactionStatus.DRAFT)
                .createdAt(Instant.now())
                .build();

        when(transactionRepository.save(captor.capture())).thenReturn(savedTransaction);

        TransactionDetailResponse response = transactionService.create(request);

        Transaction captured = captor.getValue();
        assertNotNull(response);
        assertEquals("TXN123", captured.getReference());
        assertEquals("Test Transaction", captured.getDescription());
        assertEquals(now, captured.getPostedAt());
        assertEquals(TransactionStatus.DRAFT, captured.getStatus());
        assertNotNull(response.getPostings());
        assertTrue(response.getPostings().isEmpty());

        verify(transactionRepository, times(1)).findByReference("TXN123");
        verify(transactionRepository, times(1)).save(captor.getValue());
        verify(postingRepository, never()).findByTransactionId(any());
    }

    @Test
    public void testGetById_success() {
        UUID txnId = UUID.randomUUID();
        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference("TXN123")
                .description("Test Transaction")
                .postedAt(Instant.now())
                .status(TransactionStatus.DRAFT)
                .createdAt(Instant.now())
                .build();

        when(transactionRepository.findById(txnId)).thenReturn(Optional.of(transaction));

        TransactionDetailResponse response = transactionService.getById(txnId);

        assertNotNull(response);
        assertEquals("TXN123", response.getReference());
        assertEquals("Test Transaction", response.getDescription());
        assertEquals(TransactionStatus.DRAFT, response.getStatus());

        verify(transactionRepository, times(1)).findById(txnId);
    }

    @Test
    public void testGetById_NotFound() {
        UUID txnId = UUID.randomUUID();
        when(transactionRepository.findById(txnId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> transactionService.getById(txnId));
        verify(transactionRepository, times(1)).findById(txnId);
        verify(postingRepository, never()).findByTransactionId(any());
    }

    @Test
    public void testGetByReference_Success() {
        String reference = "TXN123";
        UUID txnId = UUID.randomUUID();

        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference(reference)
                .description("Test Transaction")
                .status(TransactionStatus.DRAFT)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();

        Posting posting = Posting.builder()
                .id(UUID.randomUUID())
                .transaction(transaction)
                .account(Account.builder().id(UUID.randomUUID()).build())
                .amount(new BigDecimal("100.0000"))
                .direction(PostingDirection.DEBIT)
                .createdAt(Instant.now())
                .build();

        when(transactionRepository.findByReference(reference)).thenReturn(Optional.of(transaction));
        when(postingRepository.findByTransactionId(txnId)).thenReturn(List.of(posting));

        TransactionDetailResponse response = transactionService.getByReference(reference);

        assertNotNull(response);
        assertEquals(reference, response.getReference());
        assertEquals(TransactionStatus.DRAFT, response.getStatus());
        assertEquals(1, response.getPostings().size());
        assertEquals(PostingDirection.DEBIT, response.getPostings().get(0).getDirection());

        verify(transactionRepository, times(1)).findByReference(reference);
        verify(postingRepository, times(1)).findByTransactionId(txnId);
    }

    @Test
    public void testGetByReference_NotFound() {
        String reference = "NONEXISTENT";
        when(transactionRepository.findByReference(reference)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> transactionService.getByReference(reference));

        verify(transactionRepository, times(1)).findByReference(reference);
    }

    @Test
    public void testList_mapsPageToResponses() {
        Pageable pageable = PageRequest.of(0, 20);
        Transaction txn1 = Transaction.builder()
                .id(UUID.randomUUID())
                .reference("TXN001")
                .status(TransactionStatus.DRAFT)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();
        Transaction txn2 = Transaction.builder()
                .id(UUID.randomUUID())
                .reference("TXN002")
                .status(TransactionStatus.POSTED)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();

        when(transactionRepository.findAll(ArgumentMatchers.<Specification<Transaction>>any(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(txn1, txn2), pageable, 2));

        Page<TransactionResponse> result = transactionService.list(null, null, null, null, pageable);

        assertEquals(2, result.getTotalElements());
        assertEquals("TXN001", result.getContent().get(0).getReference());
        assertEquals(TransactionStatus.POSTED, result.getContent().get(1).getStatus());
        verify(transactionRepository).findAll(ArgumentMatchers.<Specification<Transaction>>any(), eq(pageable));
    }

    @Test
    public void testMarkAsPosted_NoPostings() {
        UUID txnId = UUID.randomUUID();

        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.DRAFT)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();

        when(transactionRepository.findByIdForUpdate(txnId)).thenReturn(Optional.of(transaction));
        when(postingRepository.findByTransactionId(txnId)).thenReturn(List.of());

        InvalidPostingException ex =
                assertThrows(InvalidPostingException.class, () -> transactionService.markAsPosted(txnId));

        assertEquals(ErrorCode.TRANSACTION_HAS_NO_POSTINGS, ex.getErrorCode());

        verify(postingRepository, times(1)).findByTransactionId(txnId);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    public void testMarkAsPosted_Success() {
        UUID txnId = UUID.randomUUID();
        UUID accountId1 = UUID.randomUUID();
        UUID accountId2 = UUID.randomUUID();

        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.DRAFT)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();

        Posting posting1 = Posting.builder()
                .id(UUID.randomUUID())
                .transaction(transaction)
                .account(Account.builder().id(accountId1).build())
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .createdAt(Instant.now())
                .build();

        Posting posting2 = Posting.builder()
                .id(UUID.randomUUID())
                .transaction(transaction)
                .account(Account.builder().id(accountId2).build())
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.CREDIT)
                .createdAt(Instant.now())
                .build();

        when(transactionRepository.findByIdForUpdate(txnId)).thenReturn(Optional.of(transaction));
        when(postingRepository.findByTransactionId(txnId)).thenReturn(List.of(posting1, posting2));

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);

        Transaction postedTransaction = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.POSTED)
                .postedAt(transaction.getPostedAt())
                .createdAt(transaction.getCreatedAt())
                .updatedAt(Instant.now())
                .build();

        when(transactionRepository.save(captor.capture())).thenReturn(postedTransaction);

        TransactionDetailResponse response = transactionService.markAsPosted(txnId);

        Transaction captured = captor.getValue();
        assertEquals(TransactionStatus.POSTED, captured.getStatus());

        assertNotNull(response);
        assertEquals(TransactionStatus.POSTED, response.getStatus());
        assertEquals(2, response.getPostings().size());
        assertEquals(PostingDirection.DEBIT, response.getPostings().get(0).getDirection());
        assertEquals(PostingDirection.CREDIT, response.getPostings().get(1).getDirection());

        verify(transactionRepository, times(1)).findByIdForUpdate(txnId);
        verify(postingRepository, times(1)).findByTransactionId(txnId);
        verify(transactionRepository, times(1)).save(any(Transaction.class));
    }

    @Test
    public void testMarkAsPosted_TransactionNotFound() {
        UUID txnId = UUID.randomUUID();
        when(transactionRepository.findByIdForUpdate(txnId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> transactionService.markAsPosted(txnId));

        verify(transactionRepository, times(1)).findByIdForUpdate(txnId);
        verify(postingRepository, never()).findByTransactionId(any());
        verify(transactionRepository, never()).save(any());
    }

    @Test
    public void testMarkAsPosted_NotInDraftState() {
        UUID txnId = UUID.randomUUID();

        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.POSTED)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();

        when(transactionRepository.findByIdForUpdate(txnId)).thenReturn(Optional.of(transaction));

        assertThrows(InvalidPostingException.class, () -> transactionService.markAsPosted(txnId));

        verify(transactionRepository, times(1)).findByIdForUpdate(txnId);
        verify(postingRepository, never()).findByTransactionId(any());
        verify(transactionRepository, never()).save(any());
    }

    @Test
    public void testMarkAsPosted_ImbalancedTransaction() {
        UUID txnId = UUID.randomUUID();
        UUID accountId1 = UUID.randomUUID();
        UUID accountId2 = UUID.randomUUID();

        Transaction transaction = Transaction.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.DRAFT)
                .postedAt(Instant.now())
                .createdAt(Instant.now())
                .build();

        Posting posting1 = Posting.builder()
                .id(UUID.randomUUID())
                .transaction(transaction)
                .account(Account.builder().id(accountId1).build())
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .createdAt(Instant.now())
                .build();

        Posting posting2 = Posting.builder()
                .id(UUID.randomUUID())
                .transaction(transaction)
                .account(Account.builder().id(accountId2).build())
                .amount(new BigDecimal("50.00"))
                .direction(PostingDirection.CREDIT)
                .createdAt(Instant.now())
                .build();

        when(transactionRepository.findByIdForUpdate(txnId)).thenReturn(Optional.of(transaction));
        when(postingRepository.findByTransactionId(txnId)).thenReturn(List.of(posting1, posting2));

        assertThrows(InvalidPostingException.class, () -> transactionService.markAsPosted(txnId));

        verify(transactionRepository, times(1)).findByIdForUpdate(txnId);
        verify(postingRepository, times(1)).findByTransactionId(txnId);
        verify(transactionRepository, never()).save(any());
    }

    private static Map<String, Object> keyValues(ILoggingEvent event) {
        return event.getKeyValuePairs().stream().collect(Collectors.toMap(kv -> kv.key, kv -> kv.value));
    }
}
