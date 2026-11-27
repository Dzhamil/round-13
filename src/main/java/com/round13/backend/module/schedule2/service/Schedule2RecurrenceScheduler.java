package com.round13.backend.module.schedule2.service;

import com.round13.backend.module.info.repo.TrainingSessionRepository;
import com.round13.backend.module.sheets.service.TrainerScheduleMirrorDelivery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

@Component
@RequiredArgsConstructor
@Slf4j
public class Schedule2RecurrenceScheduler {
    private final TrainingSessionRepository sessions;
    private final Schedule2WeeklyRecurrence recurrence;
    private final TrainerScheduleMirrorDelivery mirror;

    @Scheduled(cron = "0 */30 * * * *", zone = "Europe/Moscow")
    public void extendUpcoming() {
        var today = LocalDate.now(ZoneId.of("Europe/Moscow"));
        for (var trainer : sessions.findWeeklyTrainers()) {
            try {
                if (recurrence.extendTrainer(trainer, today, today.plusDays(35))) mirror.deliver(trainer);
            } catch (RuntimeException error) {
                log.error("Could not extend weekly schedule: trainer={}", trainer, error);
            }
        }
    }
}
