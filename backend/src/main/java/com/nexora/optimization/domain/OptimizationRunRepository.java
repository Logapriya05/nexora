package com.nexora.optimization.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OptimizationRunRepository extends JpaRepository<OptimizationRun, Long> {

    Optional<OptimizationRun> findByIdAndUserId(Long id, Long userId);

    List<OptimizationRun> findTop10ByListIdAndUserIdOrderByCreatedAtDescIdDesc(Long listId, Long userId);
}
