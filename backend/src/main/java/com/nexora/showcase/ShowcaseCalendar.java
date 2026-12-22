package com.nexora.showcase;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;

/** Which simulated day is current, and when its prices were "observed". */
record ShowcaseCalendar(ShowcaseProperties properties, Clock clock) {

    LocalDate today() {
        ZonedDateTime now = clock.instant().atZone(properties.zone());
        return now.toLocalTime().isBefore(properties.updateAt()) ? now.toLocalDate().minusDays(1) : now.toLocalDate();
    }

    Instant observedAt(LocalDate day) {
        return day.atTime(properties.updateAt()).atZone(properties.zone()).toInstant();
    }
}
