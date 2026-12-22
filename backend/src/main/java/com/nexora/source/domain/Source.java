package com.nexora.source.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Where data comes from (a feed, a CSV upload, a mock adapter). One source can expose many stores. */
@Entity
@Table(name = "sources")
public class Source {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false)
    private SourceType sourceType;

    @Column(nullable = false)
    private String status;

    @Column(name = "terms_reference")
    private String termsReference;

    /** Key of the SourceFetcher that reads this source; null if it only receives files. */
    @Column
    private String fetcher;

    /** The partner who may upload feeds; null if only administrators import. */
    @Column(name = "owner_id")
    private Long ownerId;

    protected Source() {
    }

    public Source(String name, SourceType sourceType, String termsReference) {
        this.name = name;
        this.sourceType = sourceType;
        this.status = "ACTIVE";
        this.termsReference = termsReference;
    }

    public void changeOwner(Long userId) {
        this.ownerId = userId;
    }

    public void pause() {
        this.status = "PAUSED";
    }

    public void resume() {
        this.status = "ACTIVE";
    }

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public SourceType getSourceType() { return sourceType; }
    public String getStatus() { return status; }
    public String getTermsReference() { return termsReference; }
    public Long getOwnerId() { return ownerId; }
    public String getFetcher() { return fetcher; }

    public boolean isSynthetic() {
        return sourceType == SourceType.MOCK;
    }
}
