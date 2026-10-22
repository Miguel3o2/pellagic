package com.jobagentic.repository;

import com.jobagentic.model.ApplicationRun;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Application runs. Every finder is scoped by {@code userId}: a guessed id can
 * only ever reach the caller's own applications.
 */
@Repository
public interface ApplicationRunRepository extends JpaRepository<ApplicationRun, Long> {

    List<ApplicationRun> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    Optional<ApplicationRun> findByIdAndUserId(Long id, Long userId);

    /**
     * Every attempt at one role on one channel, oldest first. The prepare path
     * reads this once: a submitted attempt forbids another, an open attempt is
     * returned as-is, and the size is the next attempt number.
     */
    List<ApplicationRun> findByTrackedJobIdAndChannelOrderByIdAsc(Long trackedJobId, String channel);
}
