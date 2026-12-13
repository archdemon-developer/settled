package com.settled.backend.repositories;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settled.backend.configuration.PostgresContainerTestConfiguration;
import com.settled.backend.enums.TransactionStatus;
import com.settled.backend.models.entities.Transaction;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerTestConfiguration.class)
public class TransactionRepositoryTests {

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    public void testFindByReference_roundTripsFromDatabase() {
        Instant postedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        transactionRepository.saveAndFlush(Transaction.builder()
                .reference("TXN001")
                .description("Salary")
                .postedAt(postedAt)
                .build());
        entityManager.clear();

        Optional<Transaction> found = transactionRepository.findByReference("TXN001");

        assertTrue(found.isPresent());
        assertEquals("Salary", found.get().getDescription());
        assertEquals(postedAt, found.get().getPostedAt());
        assertEquals(TransactionStatus.DRAFT, found.get().getStatus());
    }

    @Test
    public void testSave_duplicateReference() {
        transactionRepository.saveAndFlush(Transaction.builder()
                .reference("TXN001")
                .postedAt(Instant.now())
                .build());

        Transaction duplicate = Transaction.builder()
                .reference("TXN001")
                .postedAt(Instant.now())
                .build();

        assertThrows(DataIntegrityViolationException.class, () -> transactionRepository.saveAndFlush(duplicate));
    }
}
