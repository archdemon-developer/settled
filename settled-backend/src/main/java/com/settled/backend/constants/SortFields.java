package com.settled.backend.constants;

import java.util.Set;
import org.springframework.data.domain.Sort;

public final class SortFields {

    private SortFields() {}

    public static final Set<String> ACCOUNT_SORT_FIELDS = Set.of("code", "name", "type", "status", "createdAt");
    public static final Sort ACCOUNT_DEFAULT_SORT = Sort.by(Sort.Direction.ASC, "code");

    public static final Set<String> TRANSACTION_SORT_FIELDS = Set.of("reference", "status", "postedAt", "createdAt");
    public static final Sort TRANSACTION_DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "postedAt");
}
