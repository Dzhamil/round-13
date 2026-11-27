package com.round13.backend.module.schedule2.service;

import com.round13.backend.module.schedule2.dto.Schedule2Dtos.*;
import com.round13.backend.module.sheets.service.TrainerScheduleMirrorDelivery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class Schedule2Service {
    private final Schedule2QueryService queries;
    private final Schedule2AttendanceCommand attendanceCommand;
    private final Schedule2TrainingCommand trainingCommand;
    private final TrainerScheduleMirrorDelivery delivery;
    private final Schedule2WeeklyRecurrence recurrence;

    public List<TrainingSummary> list(UUID trainerId, LocalDate from, LocalDate to) {
        if (recurrence.extendTrainer(trainerId, from, to)) delivery.deliver(trainerId);
        return queries.list(trainerId, from, to);
    }

    public List<StudentTrainingSummary> listForStudent(UUID studentId, LocalDate from, LocalDate to) {
        for (var trainer : recurrence.trainersForStudent(studentId)) {
            if (recurrence.extendTrainer(trainer, from, to)) delivery.deliver(trainer);
        }
        return queries.listForStudent(studentId, from, to);
    }

    public TrainingDetail detail(UUID trainerId, UUID trainingId) {
        return queries.detail(trainerId, trainingId);
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public TrainingDetail create(UUID trainerId, CreateTrainingRequest request) {
        var trainingId = trainingCommand.save(trainerId, request);
        delivery.deliver(trainerId);
        return queries.freshDetail(trainerId, trainingId);
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public TrainingDetail applyAttendance(UUID trainerId, UUID trainingId, AttendanceRequest request) {
        attendanceCommand.save(trainerId, trainingId, request);
        return syncAttendance(trainerId, trainingId);
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public TrainingDetail syncAttendance(UUID trainerId, UUID trainingId) {
        queries.freshDetail(trainerId, trainingId);
        delivery.deliver(trainerId);
        return queries.freshDetail(trainerId, trainingId);
    }
}
