package com.nexora.ingestion.service;

import com.nexora.pricing.service.Freshness;
import com.nexora.pricing.service.FreshnessPolicy;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** How current each source's prices are, and whether its last import worked. */
@Service
public class SourceHealthService {

    /** freshness is that of the newest price; null when the source has no listings. */
    public record SourceHealthDto(Long id, String name, String sourceType, String status, boolean synthetic,
                                  boolean fetchable, Long ownerId, String ownerEmail,
                                  long listings, long fresh, long aging, long stale,
                                  Instant lastObservedAt, Freshness freshness,
                                  Long lastJobId, String lastJobStatus, Instant lastJobStartedAt) {
    }

    private static final String SQL = """
            select s.id, s.name, s.source_type, s.status, s.fetcher is not null as fetchable,
                   s.owner_id, u.email as owner_email,
                   coalesce(l.total, 0) as total, coalesce(l.fresh, 0) as fresh, coalesce(l.stale, 0) as stale,
                   l.last_observed_at, j.id as job_id, j.status as job_status, j.started_at as job_started_at
            from sources s
            left join users u on u.id = s.owner_id
            left join (
                select st.source_id, count(*) as total,
                       count(*) filter (where li.last_observed_at >= ?) as fresh,
                       count(*) filter (where li.last_observed_at < ?) as stale,
                       max(li.last_observed_at) as last_observed_at
                from listings li join stores st on st.id = li.store_id and li.availability <> 'DISCONTINUED'
                group by st.source_id
            ) l on l.source_id = s.id
            left join lateral (
                select id, status, started_at from ingestion_jobs
                where source_id = s.id order by started_at desc, id desc limit 1
            ) j on true
            order by s.name
            """;

    private final JdbcTemplate jdbc;
    private final FreshnessPolicy freshness;

    public SourceHealthService(JdbcTemplate jdbc, FreshnessPolicy freshness, MeterRegistry meters) {
        this.jdbc = jdbc;
        this.freshness = freshness;
        // Read from the database when the metric is requested, not on a schedule.
        Gauge.builder("nexora.listings.stale", this, SourceHealthService::countStale)
                .description("Listings whose newest price is older than nexora.pricing.stale-after").register(meters);
        Gauge.builder("nexora.matching.review.backlog", this, SourceHealthService::countReviewBacklog)
                .description("Listings waiting for a reviewer (NEEDS_REVIEW)").register(meters);
        Gauge.builder("nexora.ingestion.queue", this, SourceHealthService::countQueued)
                .description("Import jobs waiting for the worker (PENDING)").register(meters);
    }

    public List<SourceHealthDto> list() {
        return jdbc.query(SQL, this::map,
                Timestamp.from(freshness.freshCutoff()), Timestamp.from(freshness.staleCutoff()));
    }

    private SourceHealthDto map(ResultSet rs, int row) throws SQLException {
        long total = rs.getLong("total");
        long fresh = rs.getLong("fresh");
        long stale = rs.getLong("stale");
        Instant lastObserved = instant(rs, "last_observed_at");
        String type = rs.getString("source_type");
        return new SourceHealthDto(rs.getLong("id"), rs.getString("name"), type, rs.getString("status"),
                "MOCK".equals(type), rs.getBoolean("fetchable"), rs.getObject("owner_id", Long.class),
                rs.getString("owner_email"), total, fresh, total - fresh - stale, stale,
                lastObserved, lastObserved == null ? null : freshness.classify(lastObserved),
                rs.getObject("job_id", Long.class), rs.getString("job_status"), instant(rs, "job_started_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private double countStale() {
        return jdbc.queryForObject("select count(*) from listings where last_observed_at < ? and availability <> 'DISCONTINUED'", Long.class,
                Timestamp.from(freshness.staleCutoff()));
    }

    private double countQueued() {
        return jdbc.queryForObject("select count(*) from ingestion_jobs where status = 'PENDING'", Long.class);
    }

    private double countReviewBacklog() {
        return jdbc.queryForObject("select count(*) from listings where match_status = 'NEEDS_REVIEW'", Long.class);
    }
}
