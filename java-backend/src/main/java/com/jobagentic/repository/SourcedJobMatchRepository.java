package com.jobagentic.repository;

import com.jobagentic.model.SourcedJobMatch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Per-account sourcing decisions. Every finder takes the owner's id; a guessed
 * sourced-job id cannot reveal what someone else scored or decided.
 */
@Repository
public interface SourcedJobMatchRepository extends JpaRepository<SourcedJobMatch, Long> {

    Optional<SourcedJobMatch> findByUserIdAndSourcedJobId(Long userId, Long sourcedJobId);

    /** Every decision this account has made, newest first, for the data export. */
    List<SourcedJobMatch> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    List<SourcedJobMatch> findByUserIdAndSourcedJobIdIn(Long userId, Collection<Long> sourcedJobIds);

    long countByUserIdAndStatus(Long userId, String status);

    /**
     * Forgets the postings this account passed over, so a newer resume can be
     * scored against them again. Saved decisions are deliberately left alone:
     * those roles are already in the tracker and re-scoring them here would
     * silently overwrite a history the person may have moved along.
     */
    @Modifying
    @Query("delete from SourcedJobMatch m where m.userId = :userId and m.status = :status")
    int deleteByUserIdAndStatus(@Param("userId") Long userId, @Param("status") String status);
}
