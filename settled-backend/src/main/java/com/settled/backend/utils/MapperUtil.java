package com.settled.backend.utils;

import com.settled.backend.models.entities.Account;
import com.settled.backend.models.entities.Posting;
import com.settled.backend.models.entities.Transaction;
import com.settled.backend.models.responses.AccountResponse;
import com.settled.backend.models.responses.PostingResponse;
import com.settled.backend.models.responses.TransactionDetailResponse;
import com.settled.backend.models.responses.TransactionResponse;
import java.util.List;

public class MapperUtil {

    private MapperUtil() {}

    public static AccountResponse toAccountResponse(Account account) {
        if (account == null) {
            return null;
        }

        return AccountResponse.builder()
                .id(account.getId())
                .code(account.getCode())
                .name(account.getName())
                .type(account.getType())
                .status(account.getStatus())
                .createdAt(account.getCreatedAt())
                .updatedAt(account.getUpdatedAt())
                .build();
    }

    public static PostingResponse toPostingResponse(Posting posting) {
        if (posting == null) {
            return null;
        }

        return PostingResponse.builder()
                .id(posting.getId())
                .accountId(posting.getAccount().getId())
                .accountCode(posting.getAccount().getCode())
                .accountName(posting.getAccount().getName())
                .amount(posting.getAmount().setScale(4))
                .direction(posting.getDirection())
                .createdAt(posting.getCreatedAt())
                .build();
    }

    public static List<PostingResponse> toPostingResponseList(List<Posting> postings) {
        return postings.stream().map(MapperUtil::toPostingResponse).toList();
    }

    public static TransactionResponse toTransactionResponse(Transaction transaction) {

        if (transaction == null) {
            return null;
        }

        return TransactionResponse.builder()
                .id(transaction.getId())
                .reference(transaction.getReference())
                .description(transaction.getDescription())
                .postedAt(transaction.getPostedAt())
                .status(transaction.getStatus())
                .createdAt(transaction.getCreatedAt())
                .updatedAt(transaction.getUpdatedAt())
                .build();
    }

    public static TransactionDetailResponse toTransactionDetailResponse(
            Transaction transaction, List<Posting> postings) {

        if (transaction == null) {
            return null;
        }

        List<PostingResponse> postingResponses = toPostingResponseList(postings);

        return TransactionDetailResponse.builder()
                .id(transaction.getId())
                .reference(transaction.getReference())
                .description(transaction.getDescription())
                .postedAt(transaction.getPostedAt())
                .status(transaction.getStatus())
                .createdAt(transaction.getCreatedAt())
                .updatedAt(transaction.getUpdatedAt())
                .postings(postingResponses)
                .build();
    }
}
