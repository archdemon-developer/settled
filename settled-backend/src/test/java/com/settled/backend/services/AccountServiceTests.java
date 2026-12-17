package com.settled.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.settled.backend.configuration.LogCaptor;
import com.settled.backend.enums.AccountStatus;
import com.settled.backend.enums.AccountType;
import com.settled.backend.exceptions.DuplicateResourceException;
import com.settled.backend.exceptions.ResourceNotFoundException;
import com.settled.backend.models.entities.Account;
import com.settled.backend.models.requests.CreateAccountRequest;
import com.settled.backend.models.responses.AccountResponse;
import com.settled.backend.repositories.AccountRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

@ExtendWith(MockitoExtension.class)
public class AccountServiceTests {

    @Mock
    private AccountRepository accountRepository;

    @InjectMocks
    private AccountService accountService;

    @Test
    public void testCreateAccount_duplicateCode() {
        Account account = Account.builder()
                .code("ACC123")
                .name("Test Account")
                .type(AccountType.SAVINGS)
                .build();

        CreateAccountRequest request = CreateAccountRequest.builder()
                .code("ACC123")
                .name("Test Account")
                .type(AccountType.SAVINGS)
                .build();

        when(accountRepository.findByCode("ACC123")).thenReturn(Optional.of(account));
        assertThrows(DuplicateResourceException.class, () -> accountService.create(request));
        verify(accountRepository, times(1)).findByCode("ACC123");
    }

    @Test
    public void testCreateAccount_accountCreated() {
        UUID accountId = UUID.randomUUID();

        CreateAccountRequest request = CreateAccountRequest.builder()
                .code("ACC123")
                .name("Test Account")
                .type(AccountType.SAVINGS)
                .build();

        when(accountRepository.findByCode("ACC123")).thenReturn(Optional.empty());

        ArgumentCaptor<Account> captor = ArgumentCaptor.forClass(Account.class);

        Account savedAccount = Account.builder()
                .id(accountId)
                .code("ACC123")
                .name("Test Account")
                .type(AccountType.SAVINGS)
                .status(AccountStatus.ACTIVE)
                .createdAt(Instant.now())
                .build();

        when(accountRepository.save(captor.capture())).thenReturn(savedAccount);

        AccountResponse accountResponse = accountService.create(request);

        Account captured = captor.getValue();
        assertEquals("ACC123", captured.getCode());
        assertEquals("Test Account", captured.getName());
        assertEquals(AccountType.SAVINGS, captured.getType());
        assertEquals(AccountStatus.ACTIVE, captured.getStatus());

        assertEquals(request.getCode(), accountResponse.getCode());
        assertEquals(request.getName(), accountResponse.getName());
        assertEquals(request.getType(), accountResponse.getType());
        verify(accountRepository, times(1)).findByCode("ACC123");
        verify(accountRepository, times(1)).save(captor.getValue());
    }

    @Test
    public void testGetById_NoAccounts() {
        UUID id = UUID.randomUUID();
        when(accountRepository.findById(id)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> accountService.getById(id));
    }

    @Test
    public void testGetById_accountExists() {
        UUID id = UUID.randomUUID();

        Account account = Account.builder()
                .id(id)
                .code("CODE123")
                .name("ACC123")
                .status(AccountStatus.ACTIVE)
                .type(AccountType.SAVINGS)
                .build();

        when(accountRepository.findById(id)).thenReturn(Optional.of(account));

        AccountResponse accountResponse = accountService.getById(id);

        assertNotNull(accountResponse);

        assertEquals(account.getCode(), accountResponse.getCode());
        assertEquals(account.getId(), accountResponse.getId());
        assertEquals(account.getStatus(), accountResponse.getStatus());
        assertEquals(account.getName(), accountResponse.getName());
        assertEquals(account.getType(), accountResponse.getType());
        verify(accountRepository, times(1)).findById(id);
    }

    @Test
    public void testGetByCode_NoAccounts() {
        when(accountRepository.findByCode("CODE123")).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> accountService.getByCode("CODE123"));
        verify(accountRepository, times(1)).findByCode("CODE123");
    }

    @Test
    public void testGetByCode_accountExists() {

        Account account = Account.builder()
                .id(UUID.randomUUID())
                .code("CODE123")
                .name("ACC123")
                .status(AccountStatus.ACTIVE)
                .type(AccountType.SAVINGS)
                .build();

        when(accountRepository.findByCode("CODE123")).thenReturn(Optional.of(account));

        AccountResponse accountResponse = accountService.getByCode("CODE123");

        assertNotNull(accountResponse);

        assertEquals(account.getCode(), accountResponse.getCode());
        assertEquals(account.getId(), accountResponse.getId());
        assertEquals(account.getStatus(), accountResponse.getStatus());
        assertEquals(account.getName(), accountResponse.getName());
        assertEquals(account.getType(), accountResponse.getType());
        verify(accountRepository, times(1)).findByCode("CODE123");
    }

    @Test
    public void testList_mapsPageToResponses() {
        Pageable pageable = PageRequest.of(0, 20);
        List<Account> accounts = List.of(
                Account.builder()
                        .id(UUID.randomUUID())
                        .code("CODE123")
                        .name("ACC123")
                        .status(AccountStatus.ACTIVE)
                        .type(AccountType.SAVINGS)
                        .build(),
                Account.builder()
                        .id(UUID.randomUUID())
                        .code("CODE456")
                        .name("ACC456")
                        .status(AccountStatus.ACTIVE)
                        .type(AccountType.CHECKING)
                        .build());

        when(accountRepository.findAll(ArgumentMatchers.<Specification<Account>>any(), eq(pageable)))
                .thenReturn(new PageImpl<>(accounts, pageable, accounts.size()));

        Page<AccountResponse> result = accountService.list(null, null, null, pageable);

        assertEquals(2, result.getTotalElements());
        assertEquals("CODE123", result.getContent().get(0).getCode());
        assertEquals(AccountType.CHECKING, result.getContent().get(1).getType());
        verify(accountRepository).findAll(ArgumentMatchers.<Specification<Account>>any(), eq(pageable));
    }

    @Test
    public void testArchiveAccount_accountExists() {
        UUID id = UUID.randomUUID();

        Account account = Account.builder()
                .id(id)
                .code("CODE123")
                .name("ACC123")
                .status(AccountStatus.ACTIVE)
                .type(AccountType.SAVINGS)
                .createdAt(Instant.now())
                .build();

        when(accountRepository.findById(id)).thenReturn(Optional.of(account));

        ArgumentCaptor<Account> captor = ArgumentCaptor.forClass(Account.class);

        Account archivedAccount = Account.builder()
                .id(id)
                .code("CODE123")
                .name("ACC123")
                .status(AccountStatus.ARCHIVED)
                .type(AccountType.SAVINGS)
                .createdAt(account.getCreatedAt())
                .updatedAt(Instant.now())
                .build();

        when(accountRepository.save(captor.capture())).thenReturn(archivedAccount);

        AccountResponse accountResponse = accountService.archive(id);

        Account captured = captor.getValue();
        assertEquals(AccountStatus.ARCHIVED, captured.getStatus());

        assertNotNull(accountResponse);
        assertEquals(AccountStatus.ARCHIVED, accountResponse.getStatus());

        verify(accountRepository, times(1)).findById(id);
        verify(accountRepository, times(1)).save(captor.getValue());
    }

    @Test
    public void testArchiveAccount_accountNotFound() {
        UUID id = UUID.randomUUID();
        when(accountRepository.findById(id)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> accountService.archive(id));
        verify(accountRepository, times(1)).findById(id);
    }

    @Test
    public void shouldLogOnlyAccountIdWhenAccountCreated() {
        UUID accountId = UUID.randomUUID();
        CreateAccountRequest request = CreateAccountRequest.builder()
                .code("ACC123")
                .name("Test Account")
                .type(AccountType.SAVINGS)
                .build();
        Account savedAccount = Account.builder()
                .id(accountId)
                .code("ACC123")
                .name("Test Account")
                .type(AccountType.SAVINGS)
                .status(AccountStatus.ACTIVE)
                .createdAt(Instant.now())
                .build();
        when(accountRepository.findByCode("ACC123")).thenReturn(Optional.empty());
        when(accountRepository.save(ArgumentMatchers.any(Account.class))).thenReturn(savedAccount);

        try (LogCaptor logs = LogCaptor.of(AccountService.class)) {
            accountService.create(request);

            assertThat(logs.events()).hasSize(1);
            ILoggingEvent event = logs.eventAt(Level.INFO);
            assertThat(event.getFormattedMessage()).isEqualTo("Account created");
            assertThat(LogCaptor.keyValues(event)).containsOnlyKeys("accountId");
            assertThat(LogCaptor.keyValues(event).get("accountId")).isEqualTo(accountId);
        }
    }

    @Test
    public void shouldLogNothingWhenAccountCodeIsDuplicate() {
        Account existing =
                Account.builder().id(UUID.randomUUID()).code("ACC123").build();
        CreateAccountRequest request = CreateAccountRequest.builder()
                .code("ACC123")
                .name("Test Account")
                .type(AccountType.SAVINGS)
                .build();
        when(accountRepository.findByCode("ACC123")).thenReturn(Optional.of(existing));

        try (LogCaptor logs = LogCaptor.of(AccountService.class)) {
            assertThrows(DuplicateResourceException.class, () -> accountService.create(request));

            assertThat(logs.events()).isEmpty();
        }
    }

    @Test
    public void shouldLogOnlyAccountIdWhenAccountArchived() {
        UUID id = UUID.randomUUID();
        Account account = Account.builder()
                .id(id)
                .code("CODE123")
                .name("ACC123")
                .status(AccountStatus.ACTIVE)
                .type(AccountType.SAVINGS)
                .createdAt(Instant.now())
                .build();
        when(accountRepository.findById(id)).thenReturn(Optional.of(account));
        when(accountRepository.save(ArgumentMatchers.any(Account.class))).thenReturn(account);

        try (LogCaptor logs = LogCaptor.of(AccountService.class)) {
            accountService.archive(id);

            assertThat(logs.events()).hasSize(1);
            ILoggingEvent event = logs.eventAt(Level.INFO);
            assertThat(event.getFormattedMessage()).isEqualTo("Account archived");
            assertThat(LogCaptor.keyValues(event)).containsOnlyKeys("accountId");
            assertThat(LogCaptor.keyValues(event).get("accountId")).isEqualTo(id);
        }
    }
}
