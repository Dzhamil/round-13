package com.round13.backend.module.schedule2.dto;

import com.round13.backend.domain.AttendanceStatus;
import com.round13.backend.domain.AttendanceSheetSyncStatus;
import com.round13.backend.domain.TrainingType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.OffsetDateTime;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public final class Schedule2Dtos {
    private Schedule2Dtos() {}
    public record StudentTrainingSummary(UUID id, String title, TrainingType type, OffsetDateTime startTime,
                                         OffsetDateTime endTime, String timezone, String location, String trainerName) {}
    public record TrainingSummary(UUID id, String title, TrainingType type, OffsetDateTime startTime,
                                  OffsetDateTime endTime, String timezone, String location,
                                  UUID trainerId, String trainerName, int participantsCount, long version,
                                  AttendanceSheetSyncStatus attendanceSheetSyncStatus,
                                  OffsetDateTime attendanceSheetSyncAttemptedAt, OffsetDateTime attendanceSheetSyncedAt,
                                  Long pricePerPersonKopecks, boolean sheetProjectionPending) {}
    public record Participant(UUID participationId, UUID studentId, String studentName,
                              AttendanceStatus attendanceStatus, String comment, long version, boolean paid) {}
    public record TrainingDetail(TrainingSummary training, List<Participant> participants) {}
    public record AttendanceItem(@NotNull UUID participationId, @NotNull AttendanceStatus status,
                                 @Size(max=500) String comment, @PositiveOrZero long version, Boolean paid) {
        public AttendanceItem(UUID id, AttendanceStatus status, String comment, long version) {
            this(id, status, comment, version, null);
        }
    }
    public record AttendanceRequest(@NotEmpty List<@Valid AttendanceItem> participants) {}
    public record CreateTrainingRequest(@NotNull UUID requestId, @NotBlank @Size(max=256) String title,
                                        @NotNull TrainingType type, @NotNull LocalDateTime start,
                                        boolean repeatWeekly, @Min(1) @Max(1440) int durationMinutes,
                                        @NotNull @PositiveOrZero @Max(99999999999L) Long pricePerPersonKopecks,
                                        @NotNull @Size(min=1, max=500) List<@NotNull UUID> studentIds) {}
}
