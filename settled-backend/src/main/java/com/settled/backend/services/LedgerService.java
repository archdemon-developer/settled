package com.settled.backend.services;

import com.settled.backend.enums.AccountStatus;
import com.settled.backend.enums.ErrorCode;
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
import com.settled.backend.utils.MapperUtil;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class LedgerService {

    private final TransactionRepository transactionRepository;
    private final PostingRepository postingRepository;
    private final AccountRepository accountRepository;

    @Transactional
    public TransactionDetailResponse addPosting(UUID transactionId, CreatePostingRequest request) {

        Transaction transaction = transactionRepository
                .findByIdForUpdate(transactionId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        ErrorCode.TRANSACTION_NOT_FOUND,
                        String.format("Transaction with ID '%s' not found", transactionId)));

        if (transaction.getStatus() != TransactionStatus.DRAFT) {
            throw new InvalidPostingException(
                    ErrorCode.TRANSACTION_NOT_DRAFT,
                    String.format(
                            "Can only add postings to DRAFT transactions. Current state: %s", transaction.getStatus()));
        }

        Account account = accountRepository
                .findById(request.getAccountId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        ErrorCode.ACCOUNT_NOT_FOUND,
                        String.format("Account with ID '%s' not found", request.getAccountId())));

        if (account.getStatus() == AccountStatus.ARCHIVED) {
            throw new InvalidPostingException(
                    ErrorCode.ACCOUNT_ARCHIVED,
                    String.format("Account '%s' is archived and cannot receive postings", account.getCode()));
        }

        Posting posting = Posting.builder()
                .transaction(transaction)
                .account(account)
                .amount(request.getAmount())
                .direction(request.getDirection())
                .build();

        Posting saved = postingRepository.save(posting);
        log.atDebug()
                .addKeyValue("transactionId", transactionId)
                .addKeyValue("postingId", saved.getId())
                .addKeyValue("accountId", account.getId())
                .log("Posting added");

        List<Posting> allPostings = postingRepository.findByTransactionId(transactionId);
        return MapperUtil.toTransactionDetailResponse(transaction, allPostings);
    }
}
