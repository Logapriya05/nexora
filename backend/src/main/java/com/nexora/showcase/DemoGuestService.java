package com.nexora.showcase;

import com.nexora.alerts.domain.AlertCondition;
import com.nexora.alerts.service.AlertService;
import com.nexora.follows.service.FollowService;
import com.nexora.lists.service.ShoppingListService;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Gives a demo visitor something to look at, through the same services a person uses, and tidies up afterwards. */
@Service
@ConditionalOnProperty("nexora.showcase.enabled")
class DemoGuestService {

    private static final Logger log = LoggerFactory.getLogger(DemoGuestService.class);

    /** Normalized title and quantity. Seven items in four stores stay below the default limit of the multi-store search. */
    private static final Map<String, Integer> GROCERIES = new LinkedHashMap<>();

    static {
        GROCERIES.put("harvest gold sona masoori rice 5kg", 1);
        GROCERIES.put("dalwala toor dal 1kg", 1);
        GROCERIES.put("pureleaf sunflower oil 1l", 2);
        GROCERIES.put("farm fresh tomato hybrid 1kg", 2);
        GROCERIES.put("farm fresh onion nashik 1kg", 2);
        GROCERIES.put("farm fresh banana robusta 12 pcs", 1);
        GROCERIES.put("gokul farms toned milk 1l", 3);
    }

    private static final List<String> FOLLOWED = List.of("farm fresh apple shimla 1kg", "crunchway california almonds 500g",
            "harvest gold basmati rice 5kg");
    private static final String WATCHED = "crunchway california almonds 500g";
    private static final BigDecimal WATCHED_DROP = BigDecimal.TEN;

    private final JdbcTemplate jdbc;
    private final ShoppingListService lists;
    private final FollowService follows;
    private final AlertService alerts;
    private final Clock clock;

    DemoGuestService(JdbcTemplate jdbc, ShoppingListService lists, FollowService follows, AlertService alerts, Clock clock) {
        this.jdbc = jdbc;
        this.lists = lists;
        this.follows = follows;
        this.alerts = alerts;
        this.clock = clock;
    }

    /** For the logged-in guest. Products that are not there (yet) are left out. */
    @Transactional
    public void prepareAccount() {
        long listId = lists.create("Weekly groceries").id();
        GROCERIES.forEach((title, quantity) -> find(title).forEach(id -> lists.addItem(listId, id, quantity)));
        FOLLOWED.forEach(title -> find(title).forEach(follows::follow));
        find(WATCHED).stream().filter(this::hasPrice)
                .forEach(id -> alerts.create(id, AlertCondition.PERCENT_DROP, WATCHED_DROP));
    }

    private List<Long> find(String normalizedTitle) {
        return jdbc.queryForList("select id from canonical_products where normalized_title = ? and status = 'ACTIVE' order by id limit 1",
                Long.class, normalizedTitle);
    }

    /** A percentage needs a price to start from. */
    private boolean hasPrice(long productId) {
        return jdbc.queryForObject("select exists (select 1 from listings where canonical_product_id = ? "
                + "and match_status = 'MATCHED' and availability = 'IN_STOCK')", Boolean.class, productId);
    }

    /** Follows, alerts, preferences and roles go with the account; lists take their items and results along. */
    @Scheduled(initialDelayString = "PT2M", fixedDelayString = "PT1H")
    @Transactional
    public void deleteExpiredGuests() {
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("delete from shopping_lists where user_id in (select id from users where guest_until < ?)", now);
        int deleted = jdbc.update("delete from users where guest_until < ?", now);
        if (deleted > 0) {
            log.info("Deleted {} expired demo account(s)", deleted);
        }
    }
}
