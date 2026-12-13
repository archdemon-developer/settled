package com.settled.backend.repositories.specifications;

import com.settled.backend.enums.AccountStatus;
import com.settled.backend.enums.AccountType;
import com.settled.backend.models.entities.Account;
import com.settled.backend.utils.QueryUtil;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

public final class AccountSpecification {

    private AccountSpecification() {}

    public static Specification<Account> withFilters(AccountStatus status, AccountType type, String codePrefix) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (type != null) {
                predicates.add(cb.equal(root.get("type"), type));
            }
            if (codePrefix != null && !codePrefix.isBlank()) {
                predicates.add(cb.like(root.get("code"), QueryUtil.escapeLike(codePrefix.trim()) + "%", '\\'));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
