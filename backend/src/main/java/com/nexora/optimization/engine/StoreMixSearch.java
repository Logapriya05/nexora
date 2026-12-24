package com.nexora.optimization.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Finds the cheapest way to buy a list from at most {@code maxStores} stores, by branch and bound:
 * <ol>
 *   <li>Find every set of stores that can supply the whole list.</li>
 *   <li>Within a set, choose an offer for one item after the other. After each choice, work out the least the finished
 *       order could still cost: the items chosen so far, the cheapest offer for each item left, the charges that cannot
 *       be avoided any more, minus the largest coupons that can still be reached. If that is not below the best plan
 *       found so far, everything behind this choice is left out.</li>
 * </ol>
 * The least possible cost is never too high, so only plans that cannot win are left out and the result is exact.
 * Finished plans are priced by {@link EffectiveCostCalculator}, the only place that knows the real rules.
 *
 * <p>Every choice counts as one step. At {@code maxSteps} the search stops, {@link #complete()} is false, and the best
 * plan so far is not proven to be the cheapest. Amounts in the bound are whole paise.
 */
final class StoreMixSearch {

    /** The largest subtotal whose percentage can be calculated in a long without overflow. */
    private static final long PERCENT_SAFE = 100_000_000_000_000L;

    private final List<Demand> demands;
    private final EffectiveCostCalculator calculator;
    private final Instant now;
    private final long maxSteps;
    private final List<Rules> stores = new ArrayList<>();
    /** Per item, its offers with amounts for the needed quantity, in the given order. */
    private final List<List<Choice>> choices = new ArrayList<>();

    private long steps;
    private boolean complete = true;
    private long bestCost = Long.MAX_VALUE;
    private int bestStoreCount;
    private List<OrderCost> best;

    StoreMixSearch(List<Demand> demands, Map<Long, List<Offer>> options, Map<Long, StoreTerms> terms,
                   EffectiveCostCalculator calculator, Instant now, long maxSteps) {
        this.demands = demands;
        this.calculator = calculator;
        this.now = now;
        this.maxSteps = maxSteps;
        Map<Long, Integer> indexes = new TreeMap<>();
        for (Demand demand : demands) {
            List<Choice> itemChoices = new ArrayList<>();
            for (Offer offer : options.get(demand.productId())) {
                Integer index = indexes.get(offer.storeId());
                if (index == null) {
                    index = stores.size();
                    indexes.put(offer.storeId(), index);
                    StoreTerms t = terms.get(offer.storeId());
                    stores.add(new Rules(t != null ? t : StoreTerms.noRules(offer.storeId(), offer.storeName()), now));
                }
                Line line = new Line(demand, offer);
                itemChoices.add(new Choice(index, line, paise(line.subtotal()), paise(line.subtotal().add(line.shipping()))));
            }
            choices.add(itemChoices);
        }
    }

    /** The orders of the cheapest plan, or null when no plan was found. On a tie the plan with fewer stores wins. */
    List<OrderCost> run(int maxStores) {
        List<StoreSet> sets = new ArrayList<>();
        for (BitSet members : storeSets(maxStores)) {
            sets.add(new StoreSet(members));
        }
        // The most promising set first, so that a good plan is found early and rules out the others.
        sets.sort(Comparator.comparingLong((StoreSet s) -> s.leastCost).thenComparingInt(s -> s.members.length));
        for (StoreSet set : sets) {
            set.choose(0, 0);
        }
        return best;
    }

    /** False when the step limit stopped the search, so a cheaper plan may exist. */
    boolean complete() {
        return complete;
    }

    long steps() {
        return steps;
    }

    /** Every set of at most maxStores stores that can supply the whole list, built up item by item. */
    private Set<BitSet> storeSets(int maxStores) {
        Set<BitSet> sets = new LinkedHashSet<>();
        sets.add(new BitSet());
        for (List<Choice> itemChoices : choices) {
            Set<BitSet> next = new LinkedHashSet<>();
            for (BitSet set : sets) {
                for (Choice choice : itemChoices) {
                    if (!step()) {
                        return Set.of();
                    }
                    BitSet with = (BitSet) set.clone();
                    with.set(choice.store());
                    if (with.cardinality() <= maxStores) {
                        next.add(with);
                    }
                }
            }
            sets = next;
        }
        return sets;
    }

    private boolean step() {
        if (steps >= maxSteps) {
            complete = false;
            return false;
        }
        steps++;
        return true;
    }

    /** One set of stores, all of which get an order. (A plan that leaves one out belongs to a smaller set.) */
    private final class StoreSet {
        private final int[] members;
        /** Items in the order they are decided, each with its offers from these stores. */
        private final List<List<Choice>> items = new ArrayList<>();
        /** Least cost of the items from position i on. */
        private final long[] leastRest;
        /** The largest subtotal the items from position i on can add at a store: [i][store]. */
        private final long[][] mostRest;
        private final long[] subtotals = new long[stores.size()];
        private final Choice[] chosen;
        private final long leastCost;

        StoreSet(BitSet set) {
            members = set.stream().toArray();
            for (List<Choice> itemChoices : choices) {
                items.add(itemChoices.stream().filter(c -> set.get(c.store())).toList());
            }
            // The most expensive items first: they decide most of the cost, so hopeless branches end sooner.
            items.sort(Comparator.comparingLong((List<Choice> c) -> c.get(0).cost()).reversed());
            int n = items.size();
            chosen = new Choice[n];
            leastRest = new long[n + 1];
            mostRest = new long[n + 1][stores.size()];
            for (int i = n - 1; i >= 0; i--) {
                mostRest[i] = mostRest[i + 1].clone();
                long[] most = new long[stores.size()];
                long least = Long.MAX_VALUE;
                for (Choice c : items.get(i)) {
                    least = Math.min(least, c.cost());
                    most[c.store()] = Math.max(most[c.store()], c.subtotal());
                }
                leastRest[i] = leastRest[i + 1] + least;
                for (int store : members) {
                    mostRest[i][store] += most[store];
                }
            }
            leastCost = leastTotal(0, 0);
        }

        void choose(int position, long costSoFar) {
            if (!canWin(leastTotal(position, costSoFar))) {
                return;
            }
            if (position == chosen.length) {
                price();
                return;
            }
            for (Choice choice : items.get(position)) {
                if (!step()) {
                    return;
                }
                chosen[position] = choice;
                subtotals[choice.store()] += choice.subtotal();
                choose(position + 1, costSoFar + choice.cost());
                subtotals[choice.store()] -= choice.subtotal();
            }
        }

        private boolean canWin(long leastTotal) {
            return leastTotal < bestCost
                    || (leastTotal == bestCost && leastTotal != Long.MAX_VALUE && members.length < bestStoreCount);
        }

        /** Never more than any finished plan behind this point costs; MAX_VALUE when none can be valid. */
        private long leastTotal(int position, long costSoFar) {
            long total = costSoFar + leastRest[position];
            for (int store : members) {
                Rules rules = stores.get(store);
                long reachable = subtotals[store] + mostRest[position][store];
                if (reachable < rules.minOrder) {
                    return Long.MAX_VALUE;
                }
                total += rules.leastCharges(reachable);
            }
            return total;
        }

        private void price() {
            Map<Long, List<Line>> byStore = new TreeMap<>();
            for (Choice choice : chosen) {
                byStore.computeIfAbsent(choice.line().offer().storeId(), k -> new ArrayList<>()).add(choice.line());
            }
            if (byStore.size() < members.length) {
                return;
            }
            List<OrderCost> orders = new ArrayList<>(members.length);
            long total = 0;
            for (int store : members) {
                StoreTerms terms = stores.get(store).terms;
                OrderCost order = calculator.price(terms, byStore.get(terms.storeId()), now);
                if (!order.meetsMinimum()) {
                    return;
                }
                orders.add(order);
                total += paise(order.total());
            }
            if (canWin(total)) {
                orders.sort(Comparator.comparingLong(OrderCost::storeId));
                bestCost = total;
                bestStoreCount = members.length;
                best = orders;
            }
        }
    }

    /** An offer for one item. subtotal is what counts for thresholds, cost also has the item shipping. */
    private record Choice(int store, Line line, long subtotal, long cost) {
    }

    private record Discount(boolean percent, long value, long max, long minSubtotal) {

        /** The most this coupon can take off at this subtotal; rounded up, so never too little. */
        long most(long subtotal) {
            if (subtotal < minSubtotal) {
                return 0;
            }
            long amount = !percent ? value : subtotal > PERCENT_SAFE ? subtotal : (subtotal * value + 9_999) / 10_000;
            return Math.min(Math.min(amount, max), subtotal);
        }
    }

    /** What the bound needs to know about a store. */
    private static final class Rules {
        private final StoreTerms terms;
        private final long minOrder;
        private final long freeFrom;
        private final long deliveryFee;
        private final long orderFee;
        private final List<Discount> discounts;

        Rules(StoreTerms terms, Instant now) {
            this.terms = terms;
            minOrder = terms.minOrderValue() == null ? 0 : paise(terms.minOrderValue());
            freeFrom = terms.freeDeliveryThreshold() == null ? Long.MAX_VALUE : paise(terms.freeDeliveryThreshold());
            deliveryFee = paise(terms.deliveryFee());
            orderFee = paise(terms.orderFee());
            // A coupon for certain products is treated as if it counted for the whole order: at most too generous.
            discounts = terms.coupons().stream()
                    .filter(c -> c.active() && !now.isBefore(c.validFrom()) && now.isBefore(c.validTo()))
                    .map(c -> new Discount(c.type() == DiscountType.PERCENT, paise(c.value()),
                            c.maxDiscount() == null ? Long.MAX_VALUE : paise(c.maxDiscount()), paise(c.minSubtotal())))
                    .toList();
        }

        /** Delivery and order fee minus the best coupon, if the order grows as far as it can. */
        long leastCharges(long reachable) {
            long discount = 0;
            for (Discount d : discounts) {
                discount = Math.max(discount, d.most(reachable));
            }
            return (reachable >= freeFrom ? 0 : deliveryFee) + orderFee - discount;
        }
    }

    private static long paise(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY).unscaledValue().longValueExact();
    }
}
