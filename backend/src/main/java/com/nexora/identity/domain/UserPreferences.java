package com.nexora.identity.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** What an optimization run uses when the request leaves it out. */
@Entity
@Table(name = "user_preferences")
public class UserPreferences {

    @Id
    private Long userId;

    private int maxStores;

    private boolean excludeStale;

    protected UserPreferences() {
    }

    public UserPreferences(Long userId, int maxStores, boolean excludeStale) {
        this.userId = userId;
        this.maxStores = maxStores;
        this.excludeStale = excludeStale;
    }

    public int getMaxStores() {
        return maxStores;
    }

    public boolean isExcludeStale() {
        return excludeStale;
    }
}
