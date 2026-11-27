package com.round13.backend.module.schedule2.service;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class Schedule2WeeklyRecurrenceTest {
    @Test
    void generatesRequestedWeeksWithoutAnEndDateOrYearLimit() {
        var first = LocalDateTime.of(2026, 11, 23, 18, 30);
        assertThat(Schedule2WeeklyRecurrence.dates(first, LocalDate.of(2028, 11, 1), LocalDate.of(2028, 11, 30)))
                .containsExactly(LocalDateTime.of(2028, 11, 6, 18, 30), LocalDateTime.of(2028, 11, 13, 18, 30),
                        LocalDateTime.of(2028, 11, 20, 18, 30), LocalDateTime.of(2028, 11, 27, 18, 30));
        assertThat(Schedule2WeeklyRecurrence.dates(first, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 22))).isEmpty();
    }
}
