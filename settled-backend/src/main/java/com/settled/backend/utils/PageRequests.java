package com.settled.backend.utils;

import com.settled.backend.exceptions.InvalidParameterException;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

public class PageRequests {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    private PageRequests() {}

    public static Pageable of(
            Integer page, Integer size, String sort, Set<String> allowedSortFields, Sort defaultSort) {
        int pageNumber = page == null ? 0 : page;
        int pageSize = size == null ? DEFAULT_SIZE : size;

        if (pageNumber < 0) {
            throw new InvalidParameterException("page must be 0 or greater", "page");
        }

        if (pageSize < 1 || pageSize > MAX_SIZE) {
            throw new InvalidParameterException("size must be between 1 and " + MAX_SIZE, "size");
        }

        Sort requested = resolveSort(sort, allowedSortFields, defaultSort);

        Sort stable =
                requested.getOrderFor("id") != null ? requested : requested.and(Sort.by(Sort.Direction.ASC, "id"));

        return PageRequest.of(pageNumber, pageSize, stable);
    }

    private static Sort resolveSort(String sort, Set<String> allowed, Sort defaultSort) {

        if (sort == null || sort.isBlank()) {
            return defaultSort;
        }

        String[] parts = sort.split(",");
        String field = parts[0].trim();

        if (parts.length > 2 || !allowed.contains(field)) {
            throw new InvalidParameterException(
                    "sort must be one of: " + String.join(", ", new TreeSet<>(allowed)), "sort");
        }

        Sort.Direction direction = Sort.Direction.ASC;

        if (parts.length == 2) {
            direction = switch (parts[1].trim().toLowerCase()) {
                case "asc" -> Sort.Direction.ASC;
                case "desc" -> Sort.Direction.DESC;
                default -> throw new InvalidParameterException("sort direction must be asc or desc", "sort");
            };
        }

        return Sort.by(direction, field);
    }
}
