package com.round13.backend.module.sheets.service;

import com.round13.backend.domain.AttendanceStatus;
import com.round13.backend.domain.TrainingParticipantEntity;
import com.round13.backend.domain.TrainingSessionEntity;
import com.round13.backend.domain.TrainingType;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;

/** Read-only Sheets representation of the trainer's database schedule. */
public record TrainerScheduleSheetPlan(List<List<Object>> rows, List<Link> links, List<Block> blocks) {
    private static final ZoneId CLUB_ZONE = ZoneId.of("Europe/Moscow");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.uuuu HH:mm");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    public record Link(int catalogueRow, int detailRow) {}
    public record Block(int firstRow, int dateRow, int endRow, int endColumn) {}

    static TrainerScheduleSheetPlan from(String trainer, List<TrainingSessionEntity> sessions,
            Map<UUID, List<TrainingParticipantEntity>> participants, Function<UUID, String> name) {
        Map<UUID, List<TrainingSessionEntity>> grouped = new LinkedHashMap<>();
        for (var session : sessions) {
            UUID series = session.getScheduleSeriesId() == null ? session.getId() : session.getScheduleSeriesId();
            grouped.computeIfAbsent(series, ignored -> new ArrayList<>()).add(session);
        }
        List<List<Object>> rows = new ArrayList<>();
        rows.add(List.of("", "Расписание тренера: " + trainer));
        rows.add(List.of());
        rows.add(List.of("", "ID тренировки", "Тип тренировки", "Название тренировки",
                "Длительность", "Детальная таблица", "Стоимость за человека, ₽"));
        List<Link> links = new ArrayList<>();
        List<Block> blocks = new ArrayList<>();
        for (var series : grouped.values()) {
            var first = series.getFirst();
            int id = links.size() + 1;
            rows.add(List.of("", id, typeName(first.getType()), first.getTitle(), first.getDurationMinutes(),
                    "Открыть тренировку " + id, price(first)));
            links.add(new Link(rows.size() - 1, -1));
        }
        int id = 0;
        for (var series : grouped.values()) {
            rows.add(List.of());
            rows.add(List.of());
            var first = series.getFirst();
            int top = rows.size();
            var link = links.get(id);
            links.set(id, new Link(link.catalogueRow(), top));
            rows.add(List.of("", "Тренировка ID " + (++id) + " · " + first.getTitle()));
            List<Object> dates = new ArrayList<>(List.of("", "№", "Ученик"));
            List<Object> statuses = new ArrayList<>(List.of("", "", ""));
            Map<UUID, Map<UUID, TrainingParticipantEntity>> marks = new LinkedHashMap<>();
            for (var session : series) {
                dates.add(DATE.format(session.getStartTime().atZoneSameInstant(CLUB_ZONE)) + "–"
                        + TIME.format(session.getEndTime().atZoneSameInstant(CLUB_ZONE)) + " (МСК)");
                dates.add("");
                statuses.add("Оплатил");
                statuses.add("Посетил");
                for (var participant : participants.getOrDefault(session.getId(), List.of())) {
                    marks.computeIfAbsent(participant.getUser().getId(), ignored -> new HashMap<>())
                            .put(session.getId(), participant);
                }
            }
            rows.add(metadata("Тренер", trainer));
            rows.add(metadata("Вид тренировки", typeName(first.getType())));
            rows.add(metadata("Длительность, мин", first.getDurationMinutes()));
            rows.add(metadata("Место", first.getLocation() == null || first.getLocation().isBlank()
                    ? "Место не указано" : first.getLocation()));
            rows.add(metadata("Стоимость за человека, ₽", price(first)));
            rows.add(metadata("Учеников в группе", marks.size()));
            int dateRow = rows.size();
            rows.add(dates);
            rows.add(statuses);
            int number = 0;
            for (var student : marks.entrySet()) {
                List<Object> row = new ArrayList<>(List.of("", ++number, name.apply(student.getKey())));
                for (var session : series) {
                    var mark = student.getValue().get(session.getId());
                    row.add(mark == null ? "" : mark.isPaid());
                    row.add(mark == null ? "" : mark.getAttendanceStatus() == AttendanceStatus.PRESENT);
                }
                rows.add(row);
            }
            blocks.add(new Block(top, dateRow, rows.size(), dates.size()));
        }
        return new TrainerScheduleSheetPlan(rows.stream().map(List::copyOf).toList(), List.copyOf(links), List.copyOf(blocks));
    }

    private static List<Object> metadata(String label, Object value) {
        return List.of("", label, "", value);
    }

    private static Object price(TrainingSessionEntity session) {
        return session.getPricePerPersonKopecks() == null ? ""
                : BigDecimal.valueOf(session.getPricePerPersonKopecks(), 2).doubleValue();
    }

    private static String typeName(TrainingType type) {
        return switch (type) {
            case GROUP -> "Групповая";
            case PERSONAL -> "Персональная";
            default -> "Открытая";
        };
    }
}
