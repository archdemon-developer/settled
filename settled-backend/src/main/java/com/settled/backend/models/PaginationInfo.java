package com.settled.backend.models;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Page;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaginationInfo {
    private long totalElements;
    private int totalPages;
    private int page;
    private int pageSize;

    public static PaginationInfo from(Page<?> page) {
        return PaginationInfo.builder()
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .page(page.getNumber())
                .pageSize(page.getSize())
                .build();
    }
}
