package com.settled.backend.repositories;

import com.settled.backend.models.entities.Posting;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostingRepository extends JpaRepository<Posting, UUID> {
    @EntityGraph(attributePaths = "account")
    List<Posting> findByTransactionId(UUID transactionId);

    List<Posting> findByAccountId(UUID accountId);
}
