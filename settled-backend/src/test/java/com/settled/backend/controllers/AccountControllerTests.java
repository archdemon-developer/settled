package com.settled.backend.controllers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.settled.backend.configuration.TestAuthorities;
import com.settled.backend.configurations.SecurityConfiguration;
import com.settled.backend.enums.AccountStatus;
import com.settled.backend.enums.AccountType;
import com.settled.backend.enums.ErrorCode;
import com.settled.backend.exceptions.DuplicateResourceException;
import com.settled.backend.exceptions.ResourceNotFoundException;
import com.settled.backend.exceptions.handlers.SecurityErrorResponder;
import com.settled.backend.models.requests.CreateAccountRequest;
import com.settled.backend.models.responses.AccountResponse;
import com.settled.backend.services.AccountService;
import java.time.Instant;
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

@WebMvcTest(AccountController.class)
@ActiveProfiles("test")
@Import({SecurityConfiguration.class, SecurityErrorResponder.class})
public class AccountControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AccountService accountService;

    @Test
    void shouldCreateAccountSuccessfully() throws Exception {

        AccountResponse accountResponse = AccountResponse.builder()
                .id(UUID.randomUUID())
                .code("ACC001")
                .name("Cash")
                .type(AccountType.SAVINGS)
                .status(AccountStatus.ACTIVE)
                .createdAt(Instant.now())
                .updatedAt(null)
                .build();

        when(accountService.create(any(CreateAccountRequest.class))).thenReturn(accountResponse);

        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(TestAuthorities.allRoles())
                        .content("""
                    {
                        "code": "ACC001",
                        "name": "Cash",
                        "type": "SAVINGS"
                    }
                    """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.code").value(201))
                .andExpect(jsonPath("$.data.code").value("ACC001"))
                .andExpect(jsonPath("$.data.name").value("Cash"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.requestId").exists());

        verify(accountService).create(any(CreateAccountRequest.class));
    }

    @Test
    void shouldGetAccountById() throws Exception {
        UUID accountId = UUID.randomUUID();
        AccountResponse accountResponse = AccountResponse.builder()
                .id(accountId)
                .code("ACC001")
                .name("Cash")
                .type(AccountType.SAVINGS)
                .status(AccountStatus.ACTIVE)
                .createdAt(Instant.now())
                .updatedAt(null)
                .build();

        when(accountService.getById(accountId)).thenReturn(accountResponse);

        mockMvc.perform(get("/api/v1/accounts/" + accountId)
                        .with(TestAuthorities.allRoles())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.code").value("ACC001"))
                .andExpect(jsonPath("$.data.name").value("Cash"))
                .andExpect(jsonPath("$.data.type").value("SAVINGS"))
                .andExpect(jsonPath("$.requestId").exists());

        verify(accountService).getById(accountId);
    }

    @Test
    void shouldGetAccountByCode() throws Exception {
        UUID accountId = UUID.randomUUID();
        AccountResponse accountResponse = AccountResponse.builder()
                .id(accountId)
                .code("ACC001")
                .name("Cash")
                .type(AccountType.SAVINGS)
                .status(AccountStatus.ACTIVE)
                .createdAt(Instant.now())
                .updatedAt(null)
                .build();

        when(accountService.getByCode("ACC001")).thenReturn(accountResponse);

        mockMvc.perform(get("/api/v1/accounts/code/ACC001")
                        .with(TestAuthorities.allRoles())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.code").value("ACC001"))
                .andExpect(jsonPath("$.data.name").value("Cash"))
                .andExpect(jsonPath("$.requestId").exists());

        verify(accountService).getByCode("ACC001");
    }

    @Test
    void shouldListAccountsWithPaginationInfo() throws Exception {
        Pageable pageable = PageRequest.of(0, 20);
        List<AccountResponse> accounts = List.of(AccountResponse.builder()
                .id(UUID.randomUUID())
                .code("ACC001")
                .name("Cash")
                .type(AccountType.SAVINGS)
                .status(AccountStatus.ACTIVE)
                .createdAt(Instant.now())
                .build());

        when(accountService.list(isNull(), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(accounts, pageable, 45));

        mockMvc.perform(get("/api/v1/accounts")
                        .with(TestAuthorities.allRoles())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].code").value("ACC001"))
                .andExpect(jsonPath("$.paginationInfo.page").value(0))
                .andExpect(jsonPath("$.paginationInfo.pageSize").value(20))
                .andExpect(jsonPath("$.paginationInfo.totalElements").value(45))
                .andExpect(jsonPath("$.paginationInfo.totalPages").value(3));
    }

    @Test
    void shouldPassFiltersAndPagingToService() throws Exception {
        when(accountService.list(any(), any(), any(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/api/v1/accounts?status=ACTIVE&type=SAVINGS&code=CHK&page=1&size=5&sort=name,desc")
                        .with(TestAuthorities.allRoles()))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(accountService).list(eq(AccountStatus.ACTIVE), eq(AccountType.SAVINGS), eq("CHK"), captor.capture());

        Pageable pageable = captor.getValue();
        assertEquals(1, pageable.getPageNumber());
        assertEquals(5, pageable.getPageSize());
        assertEquals(Sort.Direction.DESC, pageable.getSort().getOrderFor("name").getDirection());
        assertNotNull(pageable.getSort().getOrderFor("id")); // tiebreaker
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {"size=0|size", "size=101|size", "page=-1|page", "sort=bogus|sort", "sort=name,sideways|sort"})
    void shouldRejectInvalidPagingParams(String query, String field) throws Exception {
        mockMvc.perform(get("/api/v1/accounts?" + query).with(TestAuthorities.allRoles()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value("VAL_003"))
                .andExpect(jsonPath("$.error.field").value(field));

        verifyNoInteractions(accountService);
    }

    @Test
    void shouldArchiveAccount() throws Exception {

        UUID accountId = UUID.randomUUID();
        AccountResponse archivedAccount = AccountResponse.builder()
                .id(accountId)
                .code("ACC001")
                .name("Cash")
                .type(AccountType.SAVINGS)
                .status(AccountStatus.ARCHIVED)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        when(accountService.archive(accountId)).thenReturn(archivedAccount);

        mockMvc.perform(put("/api/v1/accounts/" + accountId + "/archive")
                        .with(TestAuthorities.allRoles())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.code").value("ACC001"))
                .andExpect(jsonPath("$.data.status").value("ARCHIVED"))
                .andExpect(jsonPath("$.data.updatedAt").exists())
                .andExpect(jsonPath("$.requestId").exists());

        verify(accountService).archive(accountId);
    }

    @Test
    void shouldReturn409WithDuplicateCode() throws Exception {
        DuplicateResourceException ex = new DuplicateResourceException(
                ErrorCode.DUPLICATE_ACCOUNT_CODE, "Code 'ACC001' already exists", "code");

        when(accountService.create(any(CreateAccountRequest.class))).thenThrow(ex);

        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(TestAuthorities.allRoles())
                        .content("""
                {
                    "code": "ACC001",
                    "name": "Cash",
                    "type": "SAVINGS"
                }
                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.error.errorCode").value(ErrorCode.DUPLICATE_ACCOUNT_CODE.getCode()))
                .andExpect(jsonPath("$.error.details").value("Code 'ACC001' already exists"))
                .andExpect(jsonPath("$.error.field").value("code"))
                .andExpect(jsonPath("$.requestId").exists());

        verify(accountService).create(any(CreateAccountRequest.class));
    }

    @Test
    void shouldReturn404WhenAccountNotFound() throws Exception {
        UUID accountId = UUID.randomUUID();

        when(accountService.getById(accountId))
                .thenThrow(new ResourceNotFoundException(ErrorCode.ACCOUNT_NOT_FOUND, "Account not found"));

        mockMvc.perform(get("/api/v1/accounts/" + accountId)
                        .with(TestAuthorities.allRoles())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.requestId").exists());

        verify(accountService).getById(accountId);
    }

    @Test
    void shouldReturn400WithInvalidAccountRequest() throws Exception {
        CreateAccountRequest request = CreateAccountRequest.builder()
                .code("") // Blank code - invalid
                .name("Invalid Account")
                .type(AccountType.SAVINGS)
                .build();

        mockMvc.perform(post("/api/v1/accounts")
                        .with(TestAuthorities.allRoles())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.requestId").exists());
    }
}
