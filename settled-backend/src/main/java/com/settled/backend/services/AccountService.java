package com.settled.backend.services;

import com.settled.backend.enums.AccountStatus;
import com.settled.backend.enums.AccountType;
import com.settled.backend.enums.ErrorCode;
import com.settled.backend.exceptions.DuplicateResourceException;
import com.settled.backend.exceptions.ResourceNotFoundException;
import com.settled.backend.models.entities.Account;
import com.settled.backend.models.requests.CreateAccountRequest;
import com.settled.backend.models.responses.AccountResponse;
import com.settled.backend.repositories.AccountRepository;
import com.settled.backend.repositories.specifications.AccountSpecification;
import com.settled.backend.utils.MapperUtil;
import jakarta.transaction.Transactional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountService {

    private final AccountRepository accountRepository;

    @Transactional
    public AccountResponse create(CreateAccountRequest request) {

        if (accountRepository.findByCode(request.getCode()).isPresent()) {
            throw new DuplicateResourceException(
                    ErrorCode.DUPLICATE_ACCOUNT_CODE,
                    String.format("Code '%s' already exists", request.getCode()),
                    "code");
        }

        Account account = Account.builder()
                .code(request.getCode())
                .name(request.getName())
                .type(request.getType())
                .status(AccountStatus.ACTIVE)
                .build();

        Account saved = accountRepository.save(account);
        log.atInfo().addKeyValue("accountId", saved.getId()).log("Account created");
        return MapperUtil.toAccountResponse(saved);
    }

    public Page<AccountResponse> list(
            AccountStatus accountStatus, AccountType type, String codePrefix, Pageable pageable) {
        return accountRepository
                .findAll(AccountSpecification.withFilters(accountStatus, type, codePrefix), pageable)
                .map(MapperUtil::toAccountResponse);
    }

    public AccountResponse getById(UUID id) {
        return MapperUtil.toAccountResponse(findAccountOrThrow(id));
    }

    public AccountResponse getByCode(String code) {
        Account account = accountRepository
                .findByCode(code)
                .orElseThrow(() -> new ResourceNotFoundException(
                        ErrorCode.ACCOUNT_NOT_FOUND, String.format("Account with code '%s' not found", code), "code"));
        return MapperUtil.toAccountResponse(account);
    }

    @Transactional
    public AccountResponse archive(UUID id) {
        Account account = findAccountOrThrow(id);
        account.setStatus(AccountStatus.ARCHIVED);
        Account saved = accountRepository.save(account);
        log.atInfo().addKeyValue("accountId", saved.getId()).log("Account archived");
        return MapperUtil.toAccountResponse(saved);
    }

    private Account findAccountOrThrow(UUID id) {
        return accountRepository
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        ErrorCode.ACCOUNT_NOT_FOUND, String.format("Account with ID '%s' not found", id)));
    }
}
