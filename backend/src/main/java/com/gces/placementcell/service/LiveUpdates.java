package com.gces.placementcell.service;

import com.gces.placementcell.entity.User;
import com.gces.placementcell.entity.enums.UserRole;
import com.gces.placementcell.repository.UserRepository;
import com.gces.placementcell.security.SessionEvents;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Real-time "this changed, reload it" signals to open web pages and the student app, over the
 * session event stream. Signals are gathered during the transaction and sent once, only after it
 * commits, so a screen that reloads at once reads the new data. They carry a topic, never the data.
 */
@Slf4j
@Service
public class LiveUpdates {

    public static final String APPLICATIONS = "applications";
    public static final String JOBS = "jobs";
    public static final String PROFILE = "profile";
    public static final String NOTIFICATIONS = "notifications";
    public static final String VERIFICATIONS = "verifications";
    public static final String PLACEMENTS = "placements";

    private final SessionEvents sessionEvents;
    private final UserRepository userRepository;
    private final TaskExecutor executor;

    public LiveUpdates(SessionEvents sessionEvents, UserRepository userRepository,
                       @Qualifier("applicationTaskExecutor") TaskExecutor executor) {
        this.sessionEvents = sessionEvents;
        this.userRepository = userRepository;
        this.executor = executor;
    }

    /**
     * Signals gathered during one transaction and sent once after it commits, so a bulk change of
     * hundreds of applications still sends each user each topic once.
     */
    static final class Batch {
        final Map<String, Set<Long>> users = new LinkedHashMap<>();
        final Set<String> staff = new LinkedHashSet<>();
        final Set<String> everyone = new LinkedHashSet<>();

        boolean isEmpty() {
            return users.isEmpty() && staff.isEmpty() && everyone.isEmpty();
        }
    }

    public void toUsers(Collection<Long> userIds, String... topics) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        Batch batch = batch();
        for (String topic : topics) {
            Set<Long> ids = batch.users.computeIfAbsent(topic, t -> new HashSet<>());
            userIds.stream().filter(Objects::nonNull).forEach(ids::add);
        }
        flushIfNoTransaction(batch);
    }

    public void toUser(User user, String... topics) {
        if (user != null && user.getId() != null) {
            toUsers(List.of(user.getId()), topics);
        }
    }

    public void toStaff(String... topics) {
        Batch batch = batch();
        batch.staff.addAll(List.of(topics));
        flushIfNoTransaction(batch);
    }

    public void toEveryone(String... topics) {
        Batch batch = batch();
        batch.everyone.addAll(List.of(topics));
        flushIfNoTransaction(batch);
    }

    private Batch batch() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return new Batch();
        }
        Batch batch = (Batch) TransactionSynchronizationManager.getResource(this);
        if (batch == null) {
            Batch fresh = new Batch();
            TransactionSynchronizationManager.bindResource(this, fresh);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    TransactionSynchronizationManager.unbindResourceIfPossible(LiveUpdates.this);
                    if (status == STATUS_COMMITTED) {
                        send(fresh);
                    }
                }
            });
            batch = fresh;
        }
        return batch;
    }

    private void flushIfNoTransaction(Batch batch) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            send(batch);
        }
    }

    /** Off the request thread: writing to many streams must not slow the response. */
    private void send(Batch batch) {
        if (batch.isEmpty()) {
            return;
        }
        try {
            executor.execute(() -> deliver(batch));
        } catch (RuntimeException ex) {
            log.debug("Live update not queued: {}", ex.getMessage());
        }
    }

    void deliver(Batch batch) {
        try {
            batch.everyone.forEach(sessionEvents::broadcastChange);
            if (!batch.staff.isEmpty()) {
                Set<Long> connected = sessionEvents.connectedUserIds();
                if (!connected.isEmpty()) {
                    Set<Long> staffIds = new HashSet<>();
                    Stream.of(UserRole.ADMIN, UserRole.PLACEMENT_OFFICER, UserRole.FACULTY_ADVISOR)
                            .flatMap(role -> userRepository.findByRoleAndIsActiveTrueAndIsDeletedFalse(role).stream())
                            .map(User::getId)
                            .filter(connected::contains)
                            .forEach(staffIds::add);
                    batch.staff.forEach(topic -> sessionEvents.sendChange(staffIds, topic));
                }
            }
            batch.users.forEach((topic, ids) -> sessionEvents.sendChange(ids, topic));
        } catch (RuntimeException ex) {
            log.debug("Live update not sent: {}", ex.getMessage());
        }
    }

    /** The screens a notification of this type affects, besides the bell. */
    public static List<String> topicsFor(com.gces.placementcell.entity.enums.NotificationType type) {
        if (type == null) {
            return List.of(NOTIFICATIONS);
        }
        return switch (type.name()) {
            case "APPLICATION", "INTERVIEW" -> List.of(NOTIFICATIONS, APPLICATIONS);
            case "JOB", "PLACEMENT_DRIVE", "DEADLINE" -> List.of(NOTIFICATIONS, JOBS);
            case "VERIFICATION" -> List.of(NOTIFICATIONS, PROFILE, VERIFICATIONS);
            default -> List.of(NOTIFICATIONS);
        };
    }
}
