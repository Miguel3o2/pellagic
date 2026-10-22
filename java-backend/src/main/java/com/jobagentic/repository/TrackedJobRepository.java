package com.jobagentic.repository;

import com.jobagentic.model.TrackedJob;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Saved roles. Every finder is scoped by {@code userId}: a row is only ever
 * reachable through its owner, so a guessed id cannot read someone else's
 * history.
 */
@Repository
public interface TrackedJobRepository extends JpaRepository<TrackedJob, Long> {

    List<TrackedJob> findByUserIdOrderByUpdatedAtDescIdDesc(Long userId);

    Optional<TrackedJob> findByIdAndUserId(Long id, Long userId);

    /**
     * Used to refresh a row rather than duplicate it when the same posting is
     * saved twice (the same role can be scored repeatedly as the resume
     * changes). A list, not an Optional: nothing in the schema guarantees one
     * match, and a duplicate must degrade to picking the oldest, not to a
     * runtime exception.
     */
    List<TrackedJob> findByUserIdAndJobUrlOrderByIdAsc(Long userId, String jobUrl);

    List<TrackedJob> findByUserIdAndJobTitleAndCompanyOrderByIdAsc(Long userId, String jobTitle, String company);

    /**
     * The tracker rows behind a page of sourced postings, looked up in one
     * query so a feed of thirty roles is not thirty round trips.
     */
    List<TrackedJob> findByUserIdAndJobUrlIn(Long userId, Collection<String> jobUrls);

    long countByUserId(Long userId);

    /**
     * Roles the automation engine may consider: still to be applied for, scored
     * well enough to be worth an application, carrying both a report and a link,
     * and never attempted before.
     *
     * <p>The two {@code not exists} clauses are what keep the engine from asking
     * the same question every tick. A role with any application run has already
     * been prepared — submitted, failed, cancelled or still open — and a role
     * with a task has been looked at, including the ones that were skipped with
     * a reason. Both are finished as far as an unattended agent is concerned;
     * the customer can still apply by hand.
     *
     * <p>Best fit first, so a limited daily budget goes to the strongest
     * matches rather than the most recently saved.
     */
    @Query("""
        select j from TrackedJob j
        where j.userId = :userId
          and j.status = 'SAVED'
          and j.overall is not null and j.overall >= :minOverall
          and j.reportJson is not null and j.reportJson <> ''
          and j.jobUrl is not null and j.jobUrl <> ''
          and not exists (select r from ApplicationRun r where r.trackedJobId = j.id)
          and not exists (select t from ApplicationTask t where t.trackedJobId = j.id and t.userId = :userId)
        order by j.overall desc, j.updatedAt desc
        """)
    List<TrackedJob> findAutomationCandidates(@Param("userId") Long userId,
                                              @Param("minOverall") int minOverall,
                                              Pageable pageable);
}
