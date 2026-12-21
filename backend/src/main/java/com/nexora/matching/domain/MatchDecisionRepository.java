package com.nexora.matching.domain;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MatchDecisionRepository extends JpaRepository<MatchDecision, Long> {

    /** Newest first; the review queue keeps the first row per listing. */
    List<MatchDecision> findByListingIdInOrderByDecidedAtDescIdDesc(Collection<Long> listingIds);
}
