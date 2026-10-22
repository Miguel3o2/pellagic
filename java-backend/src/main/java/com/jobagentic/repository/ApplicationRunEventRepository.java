package com.jobagentic.repository;

import com.jobagentic.model.ApplicationRunEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/** A run's history, oldest first. Reached only through a run the caller owns. */
@Repository
public interface ApplicationRunEventRepository extends JpaRepository<ApplicationRunEvent, Long> {

    List<ApplicationRunEvent> findByRunIdOrderByCreatedAtAscIdAsc(Long runId);
}
