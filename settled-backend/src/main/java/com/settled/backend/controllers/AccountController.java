package com.settled.backend.controllers;

import com.settled.backend.constants.SortFields;
import com.settled.backend.enums.AccountStatus;
import com.settled.backend.enums.AccountType;
import com.settled.backend.models.PaginationInfo;
import com.settled.backend.models.ResponseWrapper;
import com.settled.backend.models.requests.CreateAccountRequest;
import com.settled.backend.models.responses.AccountResponse;
import com.settled.backend.services.AccountService;
import com.settled.backend.utils.PageRequests;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
@Tag(name = "Accounts", description = "APIs for managing ledger accounts")
public class AccountController {
    private final AccountService accountService;

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAuthority('LEDGER_ADMIN')")
    @Operation(
            summary = "Create account",
            description = "Creates a new account with a unique code. Accounts are the foundation of the ledger.")
    @ApiResponse(responseCode = "201", description = "Account created successfully")
    @ApiResponse(responseCode = "400", description = "Invalid request")
    @ApiResponse(responseCode = "409", description = "Duplicate account code")
    public ResponseEntity<ResponseWrapper<AccountResponse>> createAccount(
            @Valid
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            description = "Account creation details",
                            required = true,
                            content =
                                    @Content(
                                            mediaType = "application/json",
                                            schema = @Schema(implementation = CreateAccountRequest.class)))
                    @RequestBody
                    CreateAccountRequest request) {
        AccountResponse data = accountService.create(request);
        return new ResponseEntity<>(ResponseWrapper.success(HttpStatus.CREATED.value(), data), HttpStatus.CREATED);
    }

    @GetMapping(value = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAuthority('LEDGER_READ')")
    @Operation(summary = "Get account by ID")
    @ApiResponse(responseCode = "200", description = "Account found")
    @ApiResponse(responseCode = "404", description = "Account not found")
    public ResponseEntity<ResponseWrapper<AccountResponse>> getAccountById(
            @Parameter(description = "Account UUID", required = true) @PathVariable UUID id) {
        AccountResponse data = accountService.getById(id);
        return new ResponseEntity<>(ResponseWrapper.success(HttpStatus.OK.value(), data), HttpStatus.OK);
    }

    @GetMapping(value = "/code/{code}", produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAuthority('LEDGER_READ')")
    @Operation(summary = "Get account by code")
    @ApiResponse(responseCode = "200", description = "Account found")
    @ApiResponse(responseCode = "404", description = "Account not found")
    public ResponseEntity<ResponseWrapper<AccountResponse>> getAccountByCode(
            @Parameter(description = "Account code", required = true) @PathVariable String code) {
        AccountResponse data = accountService.getByCode(code);
        return new ResponseEntity<>(ResponseWrapper.success(HttpStatus.OK.value(), data), HttpStatus.OK);
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAuthority('LEDGER_READ')")
    @Operation(summary = "List accounts")
    @ApiResponse(responseCode = "200", description = "Page of accounts")
    @ApiResponse(responseCode = "400", description = "Invalid page, size, sort or filter value")
    public ResponseEntity<ResponseWrapper<List<AccountResponse>>> listAccounts(
            @Parameter(description = "Filter by account status") @RequestParam(required = false) AccountStatus status,
            @Parameter(description = "Filter by account type") @RequestParam(required = false) AccountType type,
            @Parameter(description = "Filter by code prefix") @RequestParam(required = false) String code,
            @Parameter(description = "Page number, starting at 0") @RequestParam(required = false) Integer page,
            @Parameter(description = "Page size, 1 to 100 (default 20)") @RequestParam(required = false) Integer size,
            @Parameter(description = "Sort as field,direction. Fields: code, name, type, status, createdAt")
                    @RequestParam(required = false)
                    String sort) {
        Pageable pageable =
                PageRequests.of(page, size, sort, SortFields.ACCOUNT_SORT_FIELDS, SortFields.ACCOUNT_DEFAULT_SORT);
        Page<AccountResponse> result = accountService.list(status, type, code, pageable);
        return new ResponseEntity<>(
                ResponseWrapper.success(HttpStatus.OK.value(), result.getContent(), PaginationInfo.from(result)),
                HttpStatus.OK);
    }

    @PutMapping(value = "/{id}/archive", produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAuthority('LEDGER_ADMIN')")
    @Operation(summary = "Archive account")
    @ApiResponse(responseCode = "200", description = "Account archived")
    @ApiResponse(responseCode = "404", description = "Account not found")
    public ResponseEntity<ResponseWrapper<AccountResponse>> archiveAccount(
            @Parameter(description = "Account UUID", required = true) @PathVariable UUID id) {
        AccountResponse data = accountService.archive(id);
        return new ResponseEntity<>(ResponseWrapper.success(HttpStatus.OK.value(), data), HttpStatus.OK);
    }
}
