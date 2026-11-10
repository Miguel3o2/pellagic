package com.jobagentic.repository;

import com.jobagentic.model.AiCompositionUsage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * The AI composition cost ledger.
 *
 * <p>Every finder is scoped by {@code userId}, and the sums use {@code coalesce}
 * so an account with no attempts gets zero rather than a null the API would have
 * to special-case.
 */
@Repository
public interface AiCompositionUsageRepository extends JpaRepository<AiCompositionUsage, Long> {

    List<AiCompositionUsage> findTop20ByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    long countByUserId(Long userId);

    long countByUserIdAndStatus(Long userId, String status);

    long countByUserIdAndTokenCountIsNull(Long userId);

    long countByUserIdAndCreatedAtGreaterThanEqual(Long userId, LocalDateTime since);

    long countByUserIdAndStatusAndCreatedAtGreaterThanEqual(
        Long userId, String status, LocalDateTime since);

    long countByUserIdAndTokenCountIsNullAndCreatedAtGreaterThanEqual(
        Long userId, LocalDateTime since);

    @Query("""
        select coalesce(sum(u.tokenCount), 0)
        from AiCompositionUsage u
        where u.userId = :userId
        """)
    long sumTokenCountByUserId(@Param("userId") Long userId);

    @Query("""
        select coalesce(sum(u.tokenCount), 0)
        from AiCompositionUsage u
        where u.userId = :userId and u.createdAt >= :since
        """)
    long sumTokenCountByUserIdSince(
        @Param("userId") Long userId,
        @Param("since") LocalDateTime since);

    @Query("""
        select coalesce(sum(u.costMicros), 0)
        from AiCompositionUsage u
        where u.userId = :userId
        """)
    long sumCostMicrosByUserId(@Param("userId") Long userId);

    @Query("""
        select coalesce(sum(u.costMicros), 0)
        from AiCompositionUsage u
        where u.userId = :userId and u.createdAt >= :since
        """)
    long sumCostMicrosByUserIdSince(
        @Param("userId") Long userId,
        @Param("since") LocalDateTime since);
}
