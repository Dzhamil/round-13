package com.round13.backend.module.members.controller;

import com.round13.backend.module.members.service.TrainerRosterService;
import com.round13.backend.module.members.service.TrainerRosterService.Person;
import com.round13.backend.module.members.service.TrainerStudentRegistration;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/trainer/students/schedule-roster")
@RequiredArgsConstructor
public class TrainerRosterController {
    private final TrainerRosterService roster;
    private final TrainerStudentRegistration registration;

    public record Selection(@NotNull @Size(min = 1, max = 500) List<@NotNull UUID> studentIds) {}

    @GetMapping
    public List<Person> list(Authentication auth) {
        return roster.list(UUID.fromString(auth.getName()));
    }

    @PostMapping
    public List<Person> add(Authentication auth, @Valid @RequestBody Selection selection) {
        return roster.add(UUID.fromString(auth.getName()), selection.studentIds());
    }

    @PostMapping("/new")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public Person create(Authentication auth, @Valid @RequestBody TrainerStudentRegistration.Student student) {
        return registration.create(UUID.fromString(auth.getName()), student);
    }

    @DeleteMapping("/{studentId}")
    public List<Person> remove(Authentication auth, @PathVariable UUID studentId) {
        return roster.remove(UUID.fromString(auth.getName()), studentId);
    }
}
