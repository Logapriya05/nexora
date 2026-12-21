package com.nexora.source.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A seller. Shipping and minimum-order rules will attach here for the optimizer (Day 3). */
@Entity
@Table(name = "stores")
public class Store {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_id", nullable = false)
    private Source source;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String region;

    protected Store() {
    }

    public Store(Source source, String name, String region) {
        this.source = source;
        this.name = name;
        this.region = region;
    }

    public Long getId() { return id; }
    public Source getSource() { return source; }
    public String getName() { return name; }
    public String getRegion() { return region; }
}
