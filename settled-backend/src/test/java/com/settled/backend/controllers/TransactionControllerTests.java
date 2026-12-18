package com.settled.backend.controllers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.settled.backend.configuration.TestAuthorities;
import com.settled.backend.configurations.SecurityConfiguration;
import com.settled.backend.enums.ErrorCode;
import com.settled.backend.enums.PostingDirection;
import com.settled.backend.enums.TransactionStatus;
import com.settled.backend.exceptions.InvalidPostingException;
import com.settled.backend.exceptions.ResourceNotFoundException;
import com.settled.backend.exceptions.handlers.SecurityErrorResponder;
import com.settled.backend.models.requests.CreatePostingRequest;
import com.settled.backend.models.requests.CreateTransactionRequest;
import com.settled.backend.models.responses.PostingResponse;
import com.settled.backend.models.responses.TransactionDetailResponse;
import com.settled.backend.models.responses.TransactionResponse;
import com.settled.backend.services.LedgerService;
import com.settled.backend.services.TransactionService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@WebMvcTest(TransactionController.class)
@ActiveProfiles("test")
@Import({SecurityConfiguration.class, SecurityErrorResponder.class})
class TransactionControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private TransactionService transactionService;

    @MockitoBean
    private LedgerService ledgerService;

    @Test
    void shouldCreateTransaction() throws Exception {
        UUID txnId = UUID.randomUUID();
        Instant now = Instant.now();

        CreateTransactionRequest request = CreateTransactionRequest.builder()
                .reference("TXN001")
                .description("Test Transaction")
                .postedAt(now)
                .build();

        TransactionDetailResponse response = TransactionDetailResponse.builder()
                .id(txnId)
                .reference("TXN001")
                .description("Test Transaction")
                .postings(new ArrayList<>())
                .status(TransactionStatus.DRAFT)
                .postedAt(now)
                .createdAt(now)
                .build();

        when(transactionService.create(any(CreateTransactionRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .with(TestAuthorities.allRoles()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.code").value(201))
                .andExpect(jsonPath("$.data.id").value(txnId.toString()))
                .andExpect(jsonPath("$.data.postings.length()").value(0))
                .andExpect(jsonPath("$.data.reference").value("TXN001"))
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.requestId").exists());

        verify(transactionService).create(any(CreateTransactionRequest.class));
    }

    @Test
    void shouldListTransactionsWithPaginationInfoAndDefaultSort() throws Exception {
        Instant now = Instant.now();
        List<TransactionResponse> responses = List.of(TransactionResponse.builder()
                .id(UUID.randomUUID())
                .reference("TXN001")
                .status(TransactionStatus.DRAFT)
                .postedAt(now)
                .createdAt(now)
                .build());

        when(transactionService.list(isNull(), isNull(), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(responses, PageRequest.of(0, 20), 45));

        mockMvc.perform(get("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(TestAuthorities.allRoles()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].reference").value("TXN001"))
                .andExpect(jsonPath("$.paginationInfo.totalElements").value(45))
                .andExpect(jsonPath("$.paginationInfo.totalPages").value(3))
                .andExpect(jsonPath("$.paginationInfo.page").value(0))
                .andExpect(jsonPath("$.paginationInfo.pageSize").value(20));

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(transactionService).list(isNull(), isNull(), isNull(), isNull(), captor.capture());
        assertEquals(
                Sort.Direction.DESC,
                captor.getValue().getSort().getOrderFor("postedAt").getDirection());
        assertNotNull(captor.getValue().getSort().getOrderFor("id"));
    }

    @Test
    void shouldPassFiltersAndPagingToService() throws Exception {
        when(transactionService.list(any(), any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/api/v1/transactions?status=DRAFT&postedFrom=2026-11-01T00:00:00Z"
                                + "&postedTo=2026-11-30T23:59:59Z&reference=TXN&page=2&size=10&sort=reference,asc")
                        .with(TestAuthorities.allRoles()))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(transactionService)
                .list(
                        eq(TransactionStatus.DRAFT),
                        eq(Instant.parse("2026-11-01T00:00:00Z")),
                        eq(Instant.parse("2026-11-30T23:59:59Z")),
                        eq("TXN"),
                        captor.capture());
        assertEquals(2, captor.getValue().getPageNumber());
        assertEquals(10, captor.getValue().getPageSize());
        assertEquals(
                Sort.Direction.ASC,
                captor.getValue().getSort().getOrderFor("reference").getDirection());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "size=0|size",
                "size=101|size",
                "page=-1|page",
                "sort=bogus|sort",
                "status=BOGUS|status",
                "postedFrom=banana|postedFrom",
                "postedTo=2026-11-01|postedTo"
            })
    void shouldRejectInvalidListParams(String query, String field) throws Exception {
        mockMvc.perform(get("/api/v1/transactions?" + query).with(TestAuthorities.allRoles()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value("VAL_003"))
                .andExpect(jsonPath("$.error.field").value(field));

        verifyNoInteractions(transactionService);
    }

    @Test
    void shouldGetTransaction() throws Exception {
        UUID txnId = UUID.randomUUID();
        Instant now = Instant.now();

        TransactionDetailResponse response = TransactionDetailResponse.builder()
                .id(txnId)
                .reference("TXN001")
                .description("Test Transaction")
                .postings(List.of(PostingResponse.builder()
                        .id(UUID.randomUUID())
                        .accountId(UUID.randomUUID())
                        .amount(new BigDecimal("100.00"))
                        .direction(PostingDirection.DEBIT)
                        .createdAt(now)
                        .build()))
                .status(TransactionStatus.DRAFT)
                .postedAt(now)
                .createdAt(now)
                .build();

        when(transactionService.getById(txnId)).thenReturn(response);

        mockMvc.perform(get("/api/v1/transactions/" + txnId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(TestAuthorities.allRoles()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(txnId.toString()))
                .andExpect(jsonPath("$.data.reference").value("TXN001"))
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.requestId").exists())
                .andExpect(jsonPath("$.data.postings.length()").value(1));

        verify(transactionService).getById(txnId);
    }

    @Test
    void shouldMarkAsPosted() throws Exception {
        UUID txnId = UUID.randomUUID();
        Instant now = Instant.now();

        TransactionDetailResponse response = TransactionDetailResponse.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.POSTED)
                .postings(List.of(PostingResponse.builder()
                        .accountId(UUID.randomUUID())
                        .amount(BigDecimal.valueOf(100.5000))
                        .direction(PostingDirection.DEBIT)
                        .id(UUID.randomUUID())
                        .createdAt(now)
                        .build()))
                .postedAt(now)
                .createdAt(now)
                .updatedAt(now)
                .build();

        when(transactionService.markAsPosted(txnId)).thenReturn(response);

        mockMvc.perform(post("/api/v1/transactions/" + txnId + "/post")
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(TestAuthorities.allRoles()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.postings.length()").value(1))
                .andExpect(jsonPath("$.data.status").value("POSTED"))
                .andExpect(jsonPath("$.requestId").exists());

        verify(transactionService).markAsPosted(txnId);
    }

    @Test
    void shouldAddPosting() throws Exception {
        UUID txnId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        Instant now = Instant.now();

        CreatePostingRequest request = CreatePostingRequest.builder()
                .accountId(accountId)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .build();

        TransactionDetailResponse response = TransactionDetailResponse.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.DRAFT)
                .postings(List.of(PostingResponse.builder()
                        .accountId(accountId)
                        .amount(request.getAmount())
                        .direction(request.getDirection())
                        .id(UUID.randomUUID())
                        .createdAt(now)
                        .build()))
                .postedAt(now)
                .createdAt(now)
                .build();

        when(ledgerService.addPosting(txnId, request)).thenReturn(response);

        mockMvc.perform(post("/api/v1/transactions/" + txnId + "/postings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .with(TestAuthorities.allRoles()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.code").value(201))
                .andExpect(jsonPath("$.data.id").value(txnId.toString()))
                .andExpect(jsonPath("$.data.postings.length()").value(1))
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.requestId").exists());

        verify(ledgerService, times(1)).addPosting(txnId, request);
    }

    @Test
    void shouldReturn404WhenTransactionNotFound() throws Exception {
        UUID txnId = UUID.randomUUID();

        when(transactionService.getById(txnId))
                .thenThrow(new ResourceNotFoundException(ErrorCode.TRANSACTION_NOT_FOUND, "Transaction not found"));

        mockMvc.perform(get("/api/v1/transactions/" + txnId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(TestAuthorities.allRoles()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.requestId").exists());

        verify(transactionService).getById(txnId);
    }

    @Test
    void shouldReturn409WhenAddingPostingToPostedTransaction() throws Exception {
        UUID txnId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        CreatePostingRequest request = CreatePostingRequest.builder()
                .accountId(accountId)
                .amount(new BigDecimal("100.00"))
                .direction(PostingDirection.DEBIT)
                .build();

        when(ledgerService.addPosting(txnId, request))
                .thenThrow(new InvalidPostingException(
                        ErrorCode.TRANSACTION_NOT_DRAFT, "Can only add postings to DRAFT transactions"));

        mockMvc.perform(post("/api/v1/transactions/" + txnId + "/postings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(TestAuthorities.allRoles())
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.requestId").exists());

        verify(ledgerService).addPosting(txnId, request);
    }

    @Test
    void shouldReturn400WithInvalidRequest() throws Exception {
        CreateTransactionRequest request = CreateTransactionRequest.builder()
                .reference("") // Blank reference - invalid
                .description("Test")
                .postedAt(Instant.now())
                .build();

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(TestAuthorities.allRoles())
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.requestId").exists());
    }

    @Test
    void shouldSerializePostingAmountAsString() throws Exception {
        UUID txnId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        Instant now = Instant.now();

        CreatePostingRequest request = CreatePostingRequest.builder()
                .accountId(accountId)
                .amount(new BigDecimal("100.50"))
                .direction(PostingDirection.DEBIT)
                .build();

        TransactionDetailResponse response = TransactionDetailResponse.builder()
                .id(txnId)
                .reference("TXN001")
                .status(TransactionStatus.DRAFT)
                .postedAt(now)
                .createdAt(now)
                .postings(List.of(PostingResponse.builder()
                        .id(UUID.randomUUID())
                        .accountId(accountId)
                        .accountCode("CHK001")
                        .accountName("Main Checking")
                        .amount(new BigDecimal("100.50"))
                        .direction(PostingDirection.DEBIT)
                        .createdAt(now)
                        .build()))
                .build();

        when(ledgerService.addPosting(txnId, request)).thenReturn(response);

        mockMvc.perform(post("/api/v1/transactions/" + txnId + "/postings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(TestAuthorities.allRoles())
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.postings[0].accountCode").value("CHK001"))
                .andExpect(jsonPath("$.data.postings[0].accountName").value("Main Checking"))
                .andExpect(jsonPath("$.data.postings[0].amount").value("100.50"));
    }
}
