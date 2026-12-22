package com.nexora.alerts.service;

import com.nexora.alerts.domain.PriceAlert;
import com.nexora.alerts.domain.PriceAlertRepository;
import com.nexora.alerts.domain.PriceAlertRepository.BestOffer;
import com.nexora.pricing.service.FreshnessPolicy;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.Collection;
import java.util.Optional;
import java.util.TreeSet;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Compares a product's best price with its alerts whenever one of its offers changed. Runs in the caller's
 * transaction (MANDATORY): the price and the notification about it are committed together or not at all.
 */
@Service
public class AlertEvaluator {

    private final PriceAlertRepository alerts;
    private final FreshnessPolicy freshness;
    private final Clock clock;

    public AlertEvaluator(PriceAlertRepository alerts, FreshnessPolicy freshness, Clock clock) {
        this.alerts = alerts;
        this.freshness = freshness;
        this.clock = clock;
    }

    /** Products are visited in id order, so two transactions always lock them in the same order. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void offersChanged(Collection<Long> productIds) {
        for (Long productId : new TreeSet<>(productIds)) {
            // Lock first, then read the price: the read must see what the previous lock holder committed.
            alerts.lockProduct(productId);
            alerts.findActiveByProductId(productId).forEach(alert -> evaluate(alert, bestOffer(productId, alert.getCurrency())));
        }
        alerts.flush(); // a failure must show up here, where the caller can tell it from its own
    }

    /** The caller must hold the product lock, like {@link #offersChanged}. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void evaluate(PriceAlert alert) {
        if (alert.isActive()) {
            evaluate(alert, bestOffer(alert.getProduct().getId(), alert.getCurrency()));
        }
    }

    public Optional<BestOffer> bestOffer(long productId, String currency) {
        return alerts.findBestOffer(productId, currency, freshness.staleCutoff());
    }

    private void evaluate(PriceAlert alert, Optional<BestOffer> best) {
        BigDecimal price = best.map(BestOffer::getPrice).orElse(null);
        if (alert.update(price)) {
            alerts.deliver(alert.getId(), best.orElseThrow().getObservationId(), alert.targetPrice(), clock.instant());
        }
    }
}
