package com.jobagentic.repository;

import com.jobagentic.model.TrackedJobEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * The pipeline's history. Read one role's timeline oldest-first, which is the
 * order it happened in and the order it should be read.
 *
 * <p>Nothing here deletes: the foreign key carries {@code ON DELETE CASCADE}, so
 * removing a tracked role removes its history in the database rather than in a
 * service method somebody can forget to call.
 *
 * <p>There is no finder by owner alone yet. Every reader reaches the log through
 * a role it has already proved belongs to the caller, which keeps ownership in
 * one place instead of two.
 */
@Repository
public interface TrackedJobEventRepository extends JpaRepository<TrackedJobEvent, Long> {

    List<TrackedJobEvent> findByTrackedJobIdOrderByCreatedAtAscIdAsc(Long trackedJobId);
}
