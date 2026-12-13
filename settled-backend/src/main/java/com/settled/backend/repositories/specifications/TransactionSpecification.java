package com.settled.backend.repositories.specifications;

import com.settled.backend.enums.TransactionStatus;
import com.settled.backend.models.entities.Transaction;
import com.settled.backend.utils.QueryUtil;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

public final class TransactionSpecification {
    private TransactionSpecification() {}

    public static Specification<Transaction> withFilters(
            TransactionStatus status, Instant postedFrom, Instant postedTo, String referencePrefix) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (postedFrom != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.<Instant>get("postedAt"), postedFrom));
            }
            if (postedTo != null) {
                predicates.add(cb.lessThanOrEqualTo(root.<Instant>get("postedAt"), postedTo));
            }
            if (referencePrefix != null && !referencePrefix.isBlank()) {
                predicates.add(
                        cb.like(root.get("reference"), QueryUtil.escapeLike(referencePrefix.trim()) + "%", '\\'));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
