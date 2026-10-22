package com.jobagentic.repository;

import com.jobagentic.model.ApplicationProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** The applicant's form answers. Reachable only through the owning account. */
@Repository
public interface ApplicationProfileRepository extends JpaRepository<ApplicationProfile, Long> {

    Optional<ApplicationProfile> findByUserId(Long userId);
}
