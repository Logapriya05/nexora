package com.nexora.storefront.service;

import com.nexora.common.cache.SharedCache;
import com.nexora.storefront.service.HomeService.HomeDto;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;

/**
 * The start page is the same for everybody, so it is read once and shared for a short time (DECISIONS.md D40).
 * With Redis it is shared by all instances and read again after an import (D43). Otherwise, and while Redis fails, it is
 * kept in the memory of this instance: a restart or a second instance only means reading it once more.
 */
@Component
public class HomePage {

    private record Shared(HomeDto home, Instant expires) {
    }

    private static final TypeReference<HomeDto> HOME = new TypeReference<>() {
    };

    private final HomeService service;
    private final HomeProperties properties;
    private final SharedCache cache;
    private final Clock clock;
    private volatile Shared shared;

    public HomePage(HomeService service, HomeProperties properties, SharedCache cache, Clock clock) {
        this.cache = cache;
        this.service = service;
        this.properties = properties;
        this.clock = clock;
    }

    public HomeDto get() {
        if (properties.refreshAfter().isZero()) {
            return service.home();
        }
        if (cache.isAvailable()) {
            return cache.get("home", "page", HOME, properties.refreshAfter(), service::home);
        }
        Shared current = shared;
        return isValid(current) ? current.home() : refresh();
    }

    /** One visitor reads, the others wait for that result. When reading fails nothing is kept, so the next one tries again. */
    private synchronized HomeDto refresh() {
        if (!isValid(shared)) {
            HomeDto home = service.home();
            shared = new Shared(home, clock.instant().plus(properties.refreshAfter()));
        }
        return shared.home();
    }

    private boolean isValid(Shared candidate) {
        return candidate != null && clock.instant().isBefore(candidate.expires());
    }
}
