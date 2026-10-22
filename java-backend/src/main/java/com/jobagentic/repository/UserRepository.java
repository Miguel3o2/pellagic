package com.jobagentic.repository;

import com.jobagentic.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    /** Emails are stored lower-cased, but lookups stay case-insensitive on purpose. */
    Optional<User> findByEmailIgnoreCase(String email);

    /**
     * Finds an account by the mailbox its address resolves to, so every spelling
     * of one inbox lands on the same row.
     */
    Optional<User> findByEmailCanonical(String emailCanonical);

    Optional<User> findByProviderAndProviderId(String provider, String providerId);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailCanonical(String emailCanonical);
}
