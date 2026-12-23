package com.nexora.privacy;

import com.nexora.common.api.ConflictException;
import com.nexora.identity.service.AccountPrincipal;
import com.nexora.identity.service.AccountService;
import com.nexora.identity.service.CurrentUser;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Everything stored about the caller, to take along or to delete (DECISIONS.md D51). */
@Service
public class PersonalDataService {

    private static final Logger log = LoggerFactory.getLogger(PersonalDataService.class);
    /** For the two parts that grow without a limit of their own. */
    static final int MAX_ROWS = 1000;

    public record PersonalData(Instant exportedAt, Account account, Preferences preferences, List<ShoppingList> shoppingLists,
                               List<Comparison> comparisons, List<Follow> followedProducts, List<Alert> priceAlerts,
                               List<Notification> notifications) {
    }

    public record Account(String email, String displayName, Instant createdAt, List<String> roles) {
    }

    /** Null in the export when none were saved. */
    public record Preferences(int maxStores, boolean excludeStale) {
    }

    public record ShoppingList(String name, Instant createdAt, List<Item> items) {
    }

    public record Item(String product, int quantity) {
    }

    public record Comparison(String list, Instant createdAt, String status, String plan, BigDecimal totalCost, String currency) {
    }

    public record Follow(String product, Instant since) {
    }

    public record Alert(String product, String condition, BigDecimal threshold, String currency, boolean active, Instant createdAt) {
    }

    public record Notification(String product, BigDecimal price, BigDecimal targetPrice, Instant deliveredAt) {
    }

    private record ListRow(long id, String name, Instant createdAt) {
    }

    private record ItemRow(long listId, Item item) {
    }

    private final JdbcTemplate jdbc;
    private final AccountService accounts;
    private final CurrentUser currentUser;
    private final Clock clock;

    public PersonalDataService(JdbcTemplate jdbc, AccountService accounts, CurrentUser currentUser, Clock clock) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** One snapshot, so that the parts fit together. Newest first where the number of rows is limited. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PersonalData export() {
        long user = currentUser.requireId();
        Account account = jdbc.queryForObject("""
                select email, display_name, created_at,
                       array(select role from user_roles where user_id = users.id order by role) as roles
                from users where id = ?""", (rs, i) -> new Account(rs.getString("email"), rs.getString("display_name"),
                time(rs, "created_at"), List.of((String[]) rs.getArray("roles").getArray())), user);
        Preferences preferences = accounts.findPreferences(user)
                .map(p -> new Preferences(p.getMaxStores(), p.isExcludeStale())).orElse(null);
        return new PersonalData(clock.instant(), account, preferences, shoppingLists(user),
                jdbc.query("""
                        select l.name, r.created_at, r.status, r.recommended_plan, r.total_cost, r.currency
                        from optimization_runs r join shopping_lists l on l.id = r.list_id
                        where l.user_id = ? order by r.id desc limit ?""", (rs, i) -> new Comparison(rs.getString("name"),
                        time(rs, "created_at"), rs.getString("status"), rs.getString("recommended_plan"),
                        rs.getBigDecimal("total_cost"), rs.getString("currency")), user, MAX_ROWS),
                jdbc.query("""
                        select p.brand || ' ' || p.model as product, f.created_at
                        from product_follows f join canonical_products p on p.id = f.canonical_product_id
                        where f.user_id = ? order by f.created_at desc, p.id""",
                        (rs, i) -> new Follow(rs.getString("product"), time(rs, "created_at")), user),
                jdbc.query("""
                        select p.brand || ' ' || p.model as product, a.*
                        from price_alerts a join canonical_products p on p.id = a.canonical_product_id
                        where a.user_id = ? order by a.id""", (rs, i) -> new Alert(rs.getString("product"),
                        rs.getString("condition_type"), rs.getBigDecimal("threshold"), rs.getString("currency"),
                        rs.getBoolean("active"), time(rs, "created_at")), user),
                jdbc.query("""
                        select p.brand || ' ' || p.model as product, o.price, d.target_price, d.delivered_at
                        from alert_deliveries d
                        join price_alerts a on a.id = d.alert_id
                        join canonical_products p on p.id = a.canonical_product_id
                        join price_observations o on o.id = d.observation_id
                        where a.user_id = ? order by d.id desc limit ?""", (rs, i) -> new Notification(rs.getString("product"),
                        rs.getBigDecimal("price"), rs.getBigDecimal("target_price"), time(rs, "delivered_at")), user, MAX_ROWS));
    }

    private List<ShoppingList> shoppingLists(long user) {
        Map<Long, List<Item>> items = jdbc.query("""
                select i.list_id, p.brand || ' ' || p.model as product, i.quantity
                from shopping_list_items i
                join shopping_lists l on l.id = i.list_id
                join canonical_products p on p.id = i.canonical_product_id
                where l.user_id = ? order by i.id""", (rs, i) -> new ItemRow(rs.getLong("list_id"),
                new Item(rs.getString("product"), rs.getInt("quantity"))), user).stream()
                .collect(Collectors.groupingBy(ItemRow::listId, Collectors.mapping(ItemRow::item, Collectors.toList())));
        return jdbc.query("select id, name, created_at from shopping_lists where user_id = ? order by id",
                (rs, i) -> new ListRow(rs.getLong("id"), rs.getString("name"), time(rs, "created_at")), user).stream()
                .map(list -> new ShoppingList(list.name(), list.createdAt(), items.getOrDefault(list.id(), List.of())))
                .toList();
    }

    /**
     * Deletes the caller's account and what belongs to it. If the account once did something for the site, such as deciding a
     * match, that record stays, and so does an empty account without name, email and password for it to point to.
     *
     * @param password not needed for a demo account, which has none
     */
    @Transactional
    public void deleteAccount(String password) {
        long user = currentUser.requireId();
        // Also stops other requests of this user from adding something while the rows are deleted.
        jdbc.queryForObject("select id from users where id = ? for update", Long.class, user);
        AccountPrincipal account = accounts.confirmPassword(user, password);
        if (account.getAuthorities().stream().anyMatch(a -> !"ROLE_USER".equals(a.getAuthority()))) {
            throw new ConflictException("This account has a role besides USER. Another administrator must remove the role first");
        }
        jdbc.update("delete from shopping_lists where user_id = ?", user); // with their items and comparisons
        jdbc.update("update audit_events set metadata = metadata - 'email' where entity_type = 'USER' and entity_id = ?", user);
        boolean referenced = jdbc.queryForObject("""
                select exists (select 1 from audit_events where actor_id = ?)
                    or exists (select 1 from match_decisions where reviewer_id = ?)""", Boolean.class, user, user);
        if (referenced) {
            for (String table : List.of("product_follows", "price_alerts", "user_preferences", "user_roles")) {
                jdbc.update("delete from " + table + " where user_id = ?", user);
            }
            jdbc.update("update sources set owner_id = null where owner_id = ?", user);
            jdbc.update("""
                    update users set email = 'deleted-' || id || '@deleted.invalid', display_name = 'Deleted account',
                           password_hash = null, status = 'DISABLED', credentials_version = credentials_version + 1
                    where id = ?""", user);
        } else {
            jdbc.update("delete from users where id = ?", user); // follows, alerts, preferences and roles go with it
        }
        log.info("Account {} was {} by its owner", user, referenced ? "emptied" : "deleted");
    }

    private static Instant time(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
