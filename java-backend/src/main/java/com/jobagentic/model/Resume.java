package com.jobagentic.model;

import com.jobagentic.util.Timestamps;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * One version of a person's resume, as text.
 *
 * <p>A row is written once and never edited. The latest row for an account is
 * its current resume; the older ones are the history that makes an application
 * packet auditable after the fact. Nothing here points at a {@link User}: the
 * owner is a plain id, so a resume can never be traversed toward a password
 * hash, and the database cascades the rows away with the account.
 *
 * <p>{@code contentHash} is the SHA-256 of the exact text. It is what lets a
 * save of unchanged text return the existing version instead of adding a
 * duplicate, and it is what an application packet records when it freezes.
 */
@Entity
@Table(name = "resumes")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Resume {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** The filename it arrived under, for telling two versions apart. */
    @Column(name = "name", length = 255)
    private String name;

    @Column(name = "content", nullable = false, length = 100000)
    private String content;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Timestamps.now();
        }
    }
}
