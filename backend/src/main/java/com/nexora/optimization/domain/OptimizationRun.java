package com.nexora.optimization.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One optimization request. result_json is the full explained response, replayed by GET. */
@Entity
@Table(name = "optimization_runs")
public class OptimizationRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "list_id", nullable = false)
    private Long listId;

    @Column(name = "algorithm_version", nullable = false)
    private String algorithmVersion;

    @Column(nullable = false)
    private String status;

    @Column(name = "total_cost", precision = 14, scale = 2)
    private BigDecimal totalCost;

    @Column(length = 3, columnDefinition = "bpchar(3)")
    private String currency;

    @Column(name = "recommended_plan")
    private String recommendedPlan;

    @Column(name = "duration_ms")
    private Integer durationMs;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result_json", columnDefinition = "jsonb")
    private String resultJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "run", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OptimizationResult> results = new ArrayList<>();

    protected OptimizationRun() {
    }

    public OptimizationRun(long userId, long listId, String algorithmVersion, String status, BigDecimal totalCost,
                           String currency, String recommendedPlan, int durationMs, Instant createdAt) {
        this.userId = userId;
        this.listId = listId;
        this.algorithmVersion = algorithmVersion;
        this.status = status;
        this.totalCost = totalCost;
        this.currency = currency;
        this.recommendedPlan = recommendedPlan;
        this.durationMs = durationMs;
        this.createdAt = createdAt;
    }

    public void addResult(long storeId, long listingId, int quantity, BigDecimal effectiveCost, String explanation) {
        results.add(new OptimizationResult(this, storeId, listingId, quantity, effectiveCost, explanation));
    }

    public void setResultJson(String resultJson) {
        this.resultJson = resultJson;
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public Long getListId() { return listId; }
    public String getAlgorithmVersion() { return algorithmVersion; }
    public String getStatus() { return status; }
    public BigDecimal getTotalCost() { return totalCost; }
    public String getCurrency() { return currency; }
    public String getRecommendedPlan() { return recommendedPlan; }
    public Integer getDurationMs() { return durationMs; }
    public String getResultJson() { return resultJson; }
    public Instant getCreatedAt() { return createdAt; }
    public List<OptimizationResult> getResults() { return results; }
}
