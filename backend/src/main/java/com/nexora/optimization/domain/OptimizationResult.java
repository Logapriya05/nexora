package com.nexora.optimization.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** One line of the recommended plan: which listing to buy, how many, and its item cost. */
@Entity
@Table(name = "optimization_results")
public class OptimizationResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "run_id", nullable = false)
    private OptimizationRun run;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(name = "listing_id", nullable = false)
    private Long listingId;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "effective_cost", nullable = false, precision = 14, scale = 2)
    private BigDecimal effectiveCost;

    @Column(nullable = false)
    private String explanation;

    protected OptimizationResult() {
    }

    OptimizationResult(OptimizationRun run, long storeId, long listingId, int quantity, BigDecimal effectiveCost,
                       String explanation) {
        this.run = run;
        this.storeId = storeId;
        this.listingId = listingId;
        this.quantity = quantity;
        this.effectiveCost = effectiveCost;
        this.explanation = explanation;
    }

    public Long getId() { return id; }
    public Long getStoreId() { return storeId; }
    public Long getListingId() { return listingId; }
    public int getQuantity() { return quantity; }
    public BigDecimal getEffectiveCost() { return effectiveCost; }
    public String getExplanation() { return explanation; }
}
