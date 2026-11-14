package com.jobagentic.repository;

import com.jobagentic.model.SavedSearch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Saved feed views and the digest switch.
 *
 * <p>Every account-scoped read takes the user id as well as the row id. Looking
 * a row up by id alone and checking ownership afterwards is the shape that
 * eventually forgets the check; making the query itself scoped means a foreign
 * id simply does not exist.
 */
@Repository
public interface SavedSearchRepository extends JpaRepository<SavedSearch, Long> {

    List<SavedSearch> findByUserIdOrderByCreatedAtDesc(Long userId);

    long countByUserId(Long userId);

    Optional<SavedSearch> findByIdAndUserId(Long id, Long userId);

    Optional<SavedSearch> findByDigestToken(String digestToken);

    List<SavedSearch> findByDigestEnabledTrueOrderByUserIdAscCreatedAtAsc();
}
