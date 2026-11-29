package com.settled.services;

import com.settled.enums.AccountStatus;
import com.settled.enums.AccountType;
import com.settled.enums.ErrorCode;
import com.settled.exceptions.DuplicateResourceException;
import com.settled.exceptions.ResourceNotFoundException;
import com.settled.models.entities.Account;
import com.settled.models.requests.CreateAccountRequest;
import com.settled.models.responses.AccountResponse;
import com.settled.repositories.AccountRepository;
import com.settled.repositories.specifications.AccountSpecification;
import com.settled.utils.MapperUtil;
import jakarta.transaction.Transactional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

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
        return MapperUtil.toAccountResponse(saved);
    }

    private Account findAccountOrThrow(UUID id) {
        return accountRepository
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        ErrorCode.ACCOUNT_NOT_FOUND, String.format("Account with ID '%s' not found", id)));
    }
}
