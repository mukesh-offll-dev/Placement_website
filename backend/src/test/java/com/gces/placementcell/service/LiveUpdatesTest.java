package com.gces.placementcell.service;

import com.gces.placementcell.entity.User;
import com.gces.placementcell.entity.enums.NotificationType;
import com.gces.placementcell.entity.enums.UserRole;
import com.gces.placementcell.repository.UserRepository;
import com.gces.placementcell.security.SessionEvents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LiveUpdatesTest {

    private SessionEvents sessionEvents;
    private UserRepository userRepository;
    private LiveUpdates live;

    @BeforeEach
    void setUp() {
        sessionEvents = mock(SessionEvents.class);
        userRepository = mock(UserRepository.class);
        live = new LiveUpdates(sessionEvents, userRepository, Runnable::run);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.unbindResourceIfPossible(live);
    }

    private static void complete(int status) {
        List<TransactionSynchronization> syncs = TransactionSynchronizationManager.getSynchronizations();
        TransactionSynchronizationManager.clearSynchronization();
        syncs.forEach(s -> s.afterCompletion(status));
    }

    @Test
    @DisplayName("Outside a transaction the signal is sent at once")
    void sendsImmediately() {
        live.toUsers(List.of(7L), LiveUpdates.APPLICATIONS);
        verify(sessionEvents).sendChange(Set.of(7L), LiveUpdates.APPLICATIONS);
    }

    @Test
    @DisplayName("Inside a transaction signals wait for the commit and are merged per topic")
    void batchedUntilCommit() {
        TransactionSynchronizationManager.initSynchronization();
        live.toUsers(List.of(1L), LiveUpdates.APPLICATIONS);
        live.toUsers(List.of(2L, 1L), LiveUpdates.APPLICATIONS);
        live.toEveryone(LiveUpdates.JOBS);
        live.toEveryone(LiveUpdates.JOBS);
        verify(sessionEvents, never()).sendChange(any(), anyString());
        verify(sessionEvents, never()).broadcastChange(anyString());

        complete(TransactionSynchronization.STATUS_COMMITTED);

        verify(sessionEvents, times(1)).sendChange(Set.of(1L, 2L), LiveUpdates.APPLICATIONS);
        verify(sessionEvents, times(1)).broadcastChange(LiveUpdates.JOBS);
    }

    @Test
    @DisplayName("A rolled-back transaction sends nothing")
    void nothingOnRollback() {
        TransactionSynchronizationManager.initSynchronization();
        live.toUsers(List.of(1L), LiveUpdates.PROFILE);
        complete(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(sessionEvents, never()).sendChange(any(), anyString());
    }

    @Test
    @DisplayName("Staff signals reach only connected staff accounts")
    void staffOnlyConnected() {
        User admin = new User();
        admin.setId(10L);
        User officer = new User();
        officer.setId(11L);
        when(userRepository.findByRoleAndIsActiveTrueAndIsDeletedFalse(UserRole.ADMIN)).thenReturn(List.of(admin));
        when(userRepository.findByRoleAndIsActiveTrueAndIsDeletedFalse(UserRole.PLACEMENT_OFFICER)).thenReturn(List.of(officer));
        when(sessionEvents.connectedUserIds()).thenReturn(Set.of(10L, 99L));

        live.toStaff(LiveUpdates.VERIFICATIONS);

        verify(sessionEvents).sendChange(Set.of(10L), LiveUpdates.VERIFICATIONS);
    }

    @Test
    @DisplayName("Notification types map to the screens they affect")
    void topicsForTypes() {
        assertEquals(List.of(LiveUpdates.NOTIFICATIONS, LiveUpdates.APPLICATIONS), LiveUpdates.topicsFor(NotificationType.APPLICATION));
        assertEquals(List.of(LiveUpdates.NOTIFICATIONS), LiveUpdates.topicsFor(null));
    }
}
