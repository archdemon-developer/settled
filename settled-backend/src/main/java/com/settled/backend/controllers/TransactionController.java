package com.settled.backend.controllers;

import com.settled.backend.constants.SortFields;
import com.settled.backend.enums.TransactionStatus;
import com.settled.backend.models.PaginationInfo;
import com.settled.backend.models.ResponseWrapper;
import com.settled.backend.models.requests.CreatePostingRequest;
import com.settled.backend.models.requests.CreateTransactionRequest;
import com.settled.backend.models.responses.TransactionDetailResponse;
import com.settled.backend.models.responses.TransactionResponse;
import com.settled.backend.services.LedgerService;
import com.settled.backend.services.TransactionService;
import com.settled.backend.utils.PageRequests;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/transactions")
@RequiredArgsConstructor
@Tag(name = "Transactions", description = "APIs for managing double-entry ledger transactions")
public class TransactionController {
    private final TransactionService transactionService;
    private final LedgerService ledgerService;

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAuthority('LEDGER_WRITE')")
    @Operation(
            summary = "Create transaction",
            description =
                    "Creates a new transaction in DRAFT state. The transaction is created with a unique reference and waits for postings to be added before being posted.")
    @ApiResponse(responseCode = "201", description = "Transaction created successfully")
    @ApiResponse(responseCode = "400", description = "Invalid request - missing or invalid fields")
    @ApiResponse(responseCode = "409", description = "Conflict - duplicate transaction reference")
    public ResponseEntity<ResponseWrapper<TransactionDetailResponse>> createTransaction(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            description = "Transaction details with reference and posted date",
                            required = true,
                            content =
                                    @Content(
                                            mediaType = "application/json",
                                            schema = @Schema(implementation = CreateTransactionRequest.class)))
                    @Valid
                    @RequestBody
                    CreateTransactionRequest request) {
        TransactionDetailResponse data = transactionService.create(request);
        return new ResponseEntity<>(ResponseWrapper.success(HttpStatus.CREATED.value(), data), HttpStatus.CREATED);
    }

    @GetMapping(value = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAuthority('LEDGER_READ')")
    @Operation(
            summary = "Get transaction by ID",
            description =
                    "Retrieves a transaction by its UUID. Returns the transaction details along with any postings that have been added.")
    @ApiResponse(responseCode = "200", description = "Transaction found and returned")
    @ApiResponse(responseCode = "404", description = "Transaction not found")
    public ResponseEntity<ResponseWrapper<TransactionDetailResponse>> getTransaction(
            @Parameter(description = "Transaction UUID", required = true) @PathVariable UUID id) {
        TransactionDetailResponse data = transactionService.getById(id);
        return new ResponseEntity<>(ResponseWrapper.success(HttpStatus.OK.value(), data), HttpStatus.OK);
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAuthority('LEDGER_READ')")
    @Operation(summary = "List transactions")
    @ApiResponse(responseCode = "200", description = "Page of transactions")
    @ApiResponse(responseCode = "400", description = "Invalid page, size, sort or filter value")
    public ResponseEntity<ResponseWrapper<List<TransactionResponse>>> listTransactions(
            @Parameter(description = "Filter by transaction status") @RequestParam(required = false)
                    TransactionStatus status,
            @Parameter(description = "Posted at or after, ISO-8601 instant, e.g. 2026-11-01T00:00:00Z")
                    @RequestParam(required = false)
                    Instant postedFrom,
            @Parameter(description = "Posted at or before, ISO-8601 instant, e.g. 2026-11-30T23:59:59Z")
                    @RequestParam(required = false)
                    Instant postedTo,
            @Parameter(description = "Filter by reference prefix") @RequestParam(required = false) String reference,
            @Parameter(description = "Page number, starting at 0") @RequestParam(required = false) Integer page,
            @Parameter(description = "Page size, 1 to 100 (default 20)") @RequestParam(required = false) Integer size,
            @Parameter(description = "Sort as field,direction. Fields: reference, status, postedAt, createdAt")
                    @RequestParam(required = false)
                    String sort) {
        Pageable pageable = PageRequests.of(
                page, size, sort, SortFields.TRANSACTION_SORT_FIELDS, SortFields.TRANSACTION_DEFAULT_SORT);
        Page<TransactionResponse> result = transactionService.list(status, postedFrom, postedTo, reference, pageable);
        return new ResponseEntity<>(
                ResponseWrapper.success(HttpStatus.OK.value(), result.getContent(), PaginationInfo.from(result)),
                HttpStatus.OK);
    }

    @PostMapping(value = "/{id}/post", produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAuthority('LEDGER_WRITE')")
    @Operation(
            summary = "Mark transaction as posted",
            description =
                    "Marks a DRAFT transaction as POSTED. The transaction must have at least 2 postings (1 debit + 1 credit) that balance (total debits = total credits). Once posted, the transaction is immutable.")
    @ApiResponse(responseCode = "200", description = "Transaction marked as posted")
    @ApiResponse(responseCode = "404", description = "Transaction not found")
    @ApiResponse(responseCode = "409", description = "Transaction is not in DRAFT state")
    @ApiResponse(
            responseCode = "422",
            description = "Transaction has no postings, or its debits do not equal its credits")
    public ResponseEntity<ResponseWrapper<TransactionDetailResponse>> markAsPosted(
            @Parameter(description = "Transaction UUID", required = true) @PathVariable UUID id) {
        TransactionDetailResponse data = transactionService.markAsPosted(id);
        return new ResponseEntity<>(ResponseWrapper.success(HttpStatus.OK.value(), data), HttpStatus.OK);
    }

    @PostMapping(
            value = "/{id}/postings",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAuthority('LEDGER_WRITE')")
    @Operation(
            summary = "Add posting to transaction",
            description =
                    "Adds a posting (debit or credit) to a DRAFT transaction. A posting represents a single ledger entry to an account. Multiple postings can be added to a transaction before it is posted.")
    @ApiResponse(
            responseCode = "201",
            description = "Posting added successfully. Returns the full transaction with all postings.")
    @ApiResponse(responseCode = "400", description = "Invalid posting request - invalid amount or missing fields")
    @ApiResponse(responseCode = "404", description = "Transaction or account not found")
    @ApiResponse(responseCode = "409", description = "Transaction is not in DRAFT state")
    public ResponseEntity<ResponseWrapper<TransactionDetailResponse>> addPosting(
            @Parameter(description = "Transaction UUID", required = true) @PathVariable UUID id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            description = "Posting details (account, amount, and direction)",
                            required = true,
                            content =
                                    @Content(
                                            mediaType = "application/json",
                                            schema = @Schema(implementation = CreatePostingRequest.class)))
                    @Valid
                    @RequestBody
                    CreatePostingRequest request) {
        TransactionDetailResponse data = ledgerService.addPosting(id, request);
        return new ResponseEntity<>(ResponseWrapper.success(HttpStatus.CREATED.value(), data), HttpStatus.CREATED);
    }
}
