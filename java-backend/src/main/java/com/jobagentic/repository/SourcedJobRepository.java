package com.jobagentic.repository;

import com.jobagentic.model.SourcedJob;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * The shared posting feed.
 *
 * <p>The search and match queries share one ordering rule: newest first, with
 * a posting that has no publication date falling back to when this app first
 * saw it. Without that fallback a board that omits dates would sort in an
 * arbitrary database order and the feed would look broken.
 */
@Repository
public interface SourcedJobRepository extends JpaRepository<SourcedJob, Long> {

    Optional<SourcedJob> findByProviderAndExternalId(String provider, String externalId);

    /**
     * Every row for one board, including inactive ones. A refresh needs the
     * inactive rows too: a posting that reappears must be reactivated rather
     * than inserted a second time.
     */
    List<SourcedJob> findByProviderAndBoard(String provider, String board);

    long countByActiveTrue();

    @Query("""
        select j from SourcedJob j
        where j.active = true
          and (:provider is null or j.provider = :provider)
          and (:q is null
               or lower(j.title) like :q
               or lower(j.company) like :q)
          and (:location is null or lower(j.location) like :location)
          and (:workMode is null
               or (:workMode = 'REMOTE' and j.remote = true)
               or (:workMode = 'HYBRID' and (j.remote is null or j.remote = false)
                   and lower(j.location) like '%hybrid%')
               or (:workMode = 'ONSITE' and j.remote = false
                   and (j.location is null or lower(j.location) not like '%hybrid%')))
          and (:since is null or coalesce(j.postedAt, j.firstSeenAt) >= :since)
          and (:salaryOnly = false
               or j.salaryText is not null
               or j.salaryMin is not null
               or j.salaryMax is not null)
          and (:minSalary is null
               or (j.salaryCurrency = :salaryCurrency
                   and coalesce(j.salaryAnnualMax, j.salaryAnnualMin) >= :minSalary))
          and (j.canonicalUrl is null
               or j.id = (select min(k.id) from SourcedJob k
                          where k.canonicalUrl = j.canonicalUrl
                            and k.active = true))
          and not exists (
              select r from SourcedJobReport r
              where r.sourcedJobId = j.id and r.userId = :userId)
        order by coalesce(j.postedAt, j.firstSeenAt) desc, j.id desc
        """)
    List<SourcedJob> search(@Param("userId") Long userId,
                            @Param("provider") String provider,
                            @Param("q") String q,
                            @Param("location") String location,
                            @Param("workMode") String workMode,
                            @Param("since") LocalDateTime since,
                            @Param("salaryOnly") boolean salaryOnly,
                            @Param("minSalary") BigDecimal minSalary,
                            @Param("salaryCurrency") String salaryCurrency,
                            Pageable pageable);

    @Query("""
        select count(j) from SourcedJob j
        where j.active = true
          and (:provider is null or j.provider = :provider)
          and (:q is null
               or lower(j.title) like :q
               or lower(j.company) like :q)
          and (:location is null or lower(j.location) like :location)
          and (:workMode is null
               or (:workMode = 'REMOTE' and j.remote = true)
               or (:workMode = 'HYBRID' and (j.remote is null or j.remote = false)
                   and lower(j.location) like '%hybrid%')
               or (:workMode = 'ONSITE' and j.remote = false
                   and (j.location is null or lower(j.location) not like '%hybrid%')))
          and (:since is null or coalesce(j.postedAt, j.firstSeenAt) >= :since)
          and (:salaryOnly = false
               or j.salaryText is not null
               or j.salaryMin is not null
               or j.salaryMax is not null)
          and (:minSalary is null
               or (j.salaryCurrency = :salaryCurrency
                   and coalesce(j.salaryAnnualMax, j.salaryAnnualMin) >= :minSalary))
          and (j.canonicalUrl is null
               or j.id = (select min(k.id) from SourcedJob k
                          where k.canonicalUrl = j.canonicalUrl
                            and k.active = true))
          and not exists (
              select r from SourcedJobReport r
              where r.sourcedJobId = j.id and r.userId = :userId)
        """)
    long countSearch(@Param("userId") Long userId,
                     @Param("provider") String provider,
                     @Param("q") String q,
                     @Param("location") String location,
                     @Param("workMode") String workMode,
                     @Param("since") LocalDateTime since,
                     @Param("salaryOnly") boolean salaryOnly,
                     @Param("minSalary") BigDecimal minSalary,
                     @Param("salaryCurrency") String salaryCurrency);

    /**
     * Active postings this account has never made a decision about. A decision
     * is what removes a row from this list, whether it was SAVED or SKIPPED, so
     * a re-run spends its limited scoring budget on new leads. A posting the
     * account reported as closed is not scored either.
     */
    @Query("""
        select j from SourcedJob j
        where j.active = true
          and not exists (
              select m from SourcedJobMatch m
              where m.sourcedJobId = j.id and m.userId = :userId)
          and not exists (
              select r from SourcedJobReport r
              where r.sourcedJobId = j.id and r.userId = :userId)
          and (j.canonicalUrl is null
               or j.id = (select min(k.id) from SourcedJob k
                          where k.canonicalUrl = j.canonicalUrl
                            and k.active = true))
        order by coalesce(j.postedAt, j.firstSeenAt) desc, j.id desc
        """)
    List<SourcedJob> findUnmatched(@Param("userId") Long userId, Pageable pageable);

    @Query("""
        select count(j) from SourcedJob j
        where j.active = true
          and not exists (
              select m from SourcedJobMatch m
              where m.sourcedJobId = j.id and m.userId = :userId)
          and not exists (
              select r from SourcedJobReport r
              where r.sourcedJobId = j.id and r.userId = :userId)
          and (j.canonicalUrl is null
               or j.id = (select min(k.id) from SourcedJob k
                          where k.canonicalUrl = j.canonicalUrl
                            and k.active = true))
        """)
    long countUnmatched(@Param("userId") Long userId);
}
