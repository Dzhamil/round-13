package com.round13.backend.module.members.service;

import com.round13.backend.domain.ProfileEntity;
import com.round13.backend.domain.UserEntity;
import com.round13.backend.module.members.mapper.UserTrainerLinkMapper;
import com.round13.backend.module.members.repo.UserTrainerLinkRepository;
import com.round13.backend.module.profile.repo.ProfileRepository;
import com.round13.backend.module.user.repo.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TrainerRosterService {
    public record Person(UUID id, String name, boolean linked) {}

    private final UserRepository users;
    private final UserTrainerLinkRepository links;
    private final ProfileRepository profiles;
    private final UserTrainerLinkMapper mapper;

    @Transactional(readOnly = true)
    public List<Person> list(UUID trainerId) {
        requireTrainer(trainerId);
        return listEligible(trainerId);
    }

    @Transactional
    public List<Person> add(UUID trainerId, List<UUID> selection) {
        lockTrainer(trainerId);
        var selected = new LinkedHashSet<>(selection);
        loadEligible(trainerId, selected);
        selected.removeAll(links.findStudentIds(trainerId));
        if (!selected.isEmpty()) {
            links.saveAll(selected.stream().map(id -> mapper.create(trainerId, id)).toList());
        }
        return listEligible(trainerId);
    }

    @Transactional
    public List<Person> remove(UUID trainerId, UUID studentId) {
        lockTrainer(trainerId);
        links.deleteByTrainerIdAndStudentId(trainerId, studentId);
        return listEligible(trainerId);
    }

    @Transactional(readOnly = true)
    public List<UserEntity> trainingStudents(UUID trainerId, List<UUID> ids) {
        var selected = new LinkedHashSet<>(ids);
        if (selected.size() != ids.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Один ученик выбран несколько раз");
        }
        if (!new HashSet<>(links.findStudentIds(trainerId)).containsAll(selected)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Выберите учеников из своего списка");
        }
        var eligible = loadEligible(trainerId, selected);
        return ids.stream().map(eligible::get).toList();
    }

    private UserEntity requireTrainer(UUID trainerId) {
        return requireTrainer(users.findByIdWithRole(trainerId).orElse(null));
    }

    public UserEntity lockTrainer(UUID trainerId) {
        return requireTrainer(users.findByIdForUpdate(trainerId).orElse(null));
    }

    private UserEntity requireTrainer(UserEntity user) {
        if (user == null || !user.isTrainer() || user.isBlocked() || user.isDeleted()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Действие доступно только тренеру");
        }
        return user;
    }

    private List<Person> listEligible(UUID trainerId) {
        var eligible = users.findAllWithRole().stream().filter(user -> eligible(user, trainerId)).toList();
        var names = profilesById(eligible.stream().map(UserEntity::getId).toList());
        var linked = new HashSet<>(links.findStudentIds(trainerId));
        return eligible.stream().map(user -> new Person(user.getId(), name(user, names), linked.contains(user.getId())))
                .sorted(Comparator.comparing(Person::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Person::id))
                .toList();
    }

    private Map<UUID, UserEntity> loadEligible(UUID trainerId, Set<UUID> ids) {
        var result = users.findByIdInWithRole(List.copyOf(ids)).stream().filter(user -> eligible(user, trainerId))
                .collect(Collectors.toMap(UserEntity::getId, Function.identity()));
        if (!result.keySet().containsAll(ids)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "В списке есть недоступный ученик");
        }
        return result;
    }

    private boolean eligible(UserEntity user, UUID trainerId) {
        return !user.getId().equals(trainerId) && !user.isTrainer() && !user.isBlocked() && !user.isDeleted()
                && !"ADMIN".equals(user.getRole().getCode()) && !"COACH".equals(user.getRole().getCode());
    }

    private Map<UUID, ProfileEntity> profilesById(List<UUID> ids) {
        Map<UUID, ProfileEntity> result = new HashMap<>();
        for (int start = 0; start < ids.size(); start += 500) {
            profiles.findByUserIdIn(ids.subList(start, Math.min(start + 500, ids.size())))
                    .forEach(profile -> result.put(profile.getUser().getId(), profile));
        }
        return result;
    }

    private String name(UserEntity user, Map<UUID, ProfileEntity> profilesById) {
        var profile = profilesById.get(user.getId());
        if (profile != null) {
            var name = String.join(" ", Arrays.asList(profile.getSurname(), profile.getFirstName(), profile.getPatronymic())
                    .stream().filter(Objects::nonNull).map(String::trim).filter(part -> !part.isEmpty()).toList());
            if (!name.isEmpty()) return name;
            if (profile.getFullName() != null && !profile.getFullName().isBlank()) return profile.getFullName().trim();
        }
        var identity = Arrays.asList(user.getPhone(), user.getNickname()).stream()
                .filter(Objects::nonNull).map(String::trim).filter(part -> !part.isEmpty())
                .collect(Collectors.joining(" "));
        return identity.isEmpty() ? "Участник " + user.getId().toString().substring(0, 8) : identity;
    }
}
