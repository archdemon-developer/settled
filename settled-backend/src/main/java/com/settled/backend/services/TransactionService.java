package com.settled.backend.services;

import com.settled.backend.enums.ErrorCode;
import com.settled.backend.enums.PostingDirection;
import com.settled.backend.enums.TransactionStatus;
import com.settled.backend.exceptions.DuplicateResourceException;
import com.settled.backend.exceptions.InvalidPostingException;
import com.settled.backend.exceptions.ResourceNotFoundException;
import com.settled.backend.models.entities.Posting;
import com.settled.backend.models.entities.Transaction;
import com.settled.backend.models.requests.CreateTransactionRequest;
import com.settled.backend.models.responses.TransactionDetailResponse;
import com.settled.backend.models.responses.TransactionResponse;
import com.settled.backend.repositories.PostingRepository;
import com.settled.backend.repositories.TransactionRepository;
import com.settled.backend.repositories.specifications.TransactionSpecification;
import com.settled.backend.utils.MapperUtil;
import jakarta.transaction.Transactional;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final PostingRepository postingRepository;

    @Transactional
    public TransactionDetailResponse create(CreateTransactionRequest request) {

        if (transactionRepository.findByReference(request.getReference()).isPresent()) {
            throw new DuplicateResourceException(
                    ErrorCode.DUPLICATE_TRANSACTION_REFERENCE,
                    String.format("Transaction reference '%s' already exists", request.getReference()),
                    "reference");
        }

        Transaction transaction = Transaction.builder()
                .reference(request.getReference())
                .description(request.getDescription())
                .postedAt(request.getPostedAt())
                .status(TransactionStatus.DRAFT)
                .build();

        Transaction saved = transactionRepository.save(transaction);
        log.atInfo().addKeyValue("transactionId", saved.getId()).log("Transaction created");
        return MapperUtil.toTransactionDetailResponse(saved, new ArrayList<>());
    }

    @Transactional
    public TransactionDetailResponse markAsPosted(UUID id) {
        Transaction transaction = transactionRepository
                .findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        ErrorCode.TRANSACTION_NOT_FOUND, String.format("Transaction with ID '%s' not found", id)));

        if (transaction.getStatus() != TransactionStatus.DRAFT) {
            throw new InvalidPostingException(
                    ErrorCode.TRANSACTION_NOT_DRAFT,
                    String.format(
                            "Transaction must be in DRAFT state to post. Current state: %s", transaction.getStatus()));
        }

        List<Posting> postings = postingRepository.findByTransactionId(id);

        if (postings.isEmpty()) {
            throw new InvalidPostingException(
                    ErrorCode.TRANSACTION_HAS_NO_POSTINGS,
                    String.format("Transaction '%s' has no postings and cannot be posted", id));
        }

        BigDecimal totalDebits = sumByDirection(postings, PostingDirection.DEBIT);
        BigDecimal totalCredits = sumByDirection(postings, PostingDirection.CREDIT);

        if (totalDebits.compareTo(totalCredits) != 0) {
            throw new InvalidPostingException(
                    ErrorCode.INVALID_POSTING,
                    String.format("Transaction does not balance. Debits: %s, Credits: %s", totalDebits, totalCredits));
        }

        transaction.setStatus(TransactionStatus.POSTED);
        Transaction saved = transactionRepository.save(transaction);
        log.atInfo()
                .addKeyValue("transactionId", saved.getId())
                .addKeyValue("postingCount", postings.size())
                .log("Transaction posted");
        return MapperUtil.toTransactionDetailResponse(saved, postings);
    }

    public TransactionDetailResponse getById(UUID id) {
        Transaction transaction = transactionRepository
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        ErrorCode.TRANSACTION_NOT_FOUND, String.format("Transaction with ID '%s' not found", id)));
        List<Posting> postings = postingRepository.findByTransactionId(id);
        return MapperUtil.toTransactionDetailResponse(transaction, postings);
    }

    public TransactionDetailResponse getByReference(String reference) {
        Transaction transaction = transactionRepository
                .findByReference(reference)
                .orElseThrow(() -> new ResourceNotFoundException(
                        ErrorCode.TRANSACTION_NOT_FOUND,
                        String.format("Transaction with reference '%s' not found", reference)));
        List<Posting> postings = postingRepository.findByTransactionId(transaction.getId());
        return MapperUtil.toTransactionDetailResponse(transaction, postings);
    }

    public Page<TransactionResponse> list(
            TransactionStatus status, Instant postedFrom, Instant postedTo, String referencePrefix, Pageable pageable) {
        return transactionRepository
                .findAll(TransactionSpecification.withFilters(status, postedFrom, postedTo, referencePrefix), pageable)
                .map(MapperUtil::toTransactionResponse);
    }

    private BigDecimal sumByDirection(List<Posting> postings, PostingDirection direction) {
        return postings.stream()
                .filter(posting -> posting.getDirection() == direction)
                .map(posting -> posting.getAmount())
                .reduce(BigDecimal.ZERO, (first, second) -> first.add(second));
    }
}
