package com.jobagentic.repository;

import com.jobagentic.model.ApplicationTask;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** The automation queue. Every finder is scoped by the task's owner. */
@Repository
public interface ApplicationTaskRepository extends JpaRepository<ApplicationTask, Long> {

    List<ApplicationTask> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    Optional<ApplicationTask> findByIdAndUserId(Long id, Long userId);

    /** The oldest waiting task, which is the one a browser should take next. */
    List<ApplicationTask> findByUserIdAndStateOrderByCreatedAtAscIdAsc(Long userId, String state);

    long countByUserIdAndStateIn(Long userId, Collection<String> states);

    /**
     * Today's task count, excluding skips: skipped roles were never sent and must
     * not consume the daily budget.
     */
    long countByUserIdAndCreatedAtGreaterThanEqualAndStateNot(Long userId, LocalDateTime from, String state);

    /** Claims whose lease has run out, so the sweep can put them back. */
    List<ApplicationTask> findByStateAndLeaseUntilBefore(String state, LocalDateTime moment);
}
