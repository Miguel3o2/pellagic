package com.jobagentic.repository;

import com.jobagentic.model.ApplicationUsage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

/** The quota ledger. Counted within a period, never reset by a counter. */
@Repository
public interface ApplicationUsageRepository extends JpaRepository<ApplicationUsage, Long> {

    long countByUserIdAndConsumedAtGreaterThanEqual(Long userId, LocalDateTime from);

    /** The idempotency guard: reporting the same task twice consumes once. */
    boolean existsByTaskId(Long taskId);
}
