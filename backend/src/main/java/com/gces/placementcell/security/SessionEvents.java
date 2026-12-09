package com.gces.placementcell.security;

import com.gces.placementcell.service.AccountNoticeMailer;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Pushes "your account changed, check your session" to a signed-in browser the moment an admin
 * deactivates, deletes or edits that account, or its password changes, so an open screen is signed
 * out at once instead of on the next poll. The message carries no data: the browser simply asks the
 * server, which answers 401 for a dead session or 200 when nothing that matters changed.
 *
 * The signal fires after the changing transaction commits, so the browser's re-check cannot read the
 * old state. Streams are in-memory, per server instance; the browser also keeps a slower poll as a
 * fallback.
 */
@Slf4j
@Component
public class SessionEvents {

    private static final long STREAM_TIMEOUT_MS = 30 * 60 * 1000L;

    private final TokenProvider tokenProvider;
    private final Map<Long, List<SseEmitter>> streams = new ConcurrentHashMap<>();

    public SessionEvents(TokenProvider tokenProvider) {
        this.tokenProvider = tokenProvider;
    }

    @PostConstruct
    void listenForAccountChanges() {
        tokenProvider.addEvictionListener(userId -> AccountNoticeMailer.afterCommit(() -> notifyUser(userId)));
    }

    /** Opens a stream for one signed-in user. */
    public SseEmitter subscribe(Long userId) {
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        List<SseEmitter> mine = streams.computeIfAbsent(userId, id -> new CopyOnWriteArrayList<>());
        mine.add(emitter);
        Runnable remove = () -> mine.remove(emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(e -> remove.run());
        try {
            emitter.send(SseEmitter.event().name("ready").data("ok"));
        } catch (IOException | IllegalStateException ex) {
            remove.run();
        }
        return emitter;
    }

    /**
     * Tells these users' open screens that something they show changed (topic: applications, jobs,
     * profile, notifications, verifications, placements). The screen reloads that data itself; the
     * message carries no data. Callers send it after the change is committed.
     */
    public void sendChange(Collection<Long> userIds, String topic) {
        if (userIds == null) {
            return;
        }
        for (Long userId : new java.util.HashSet<>(userIds)) {
            send(streams.get(userId), "change", topic);
        }
    }

    /** The same signal to every open stream (job list changes that everyone sees). */
    public void broadcastChange(String topic) {
        streams.values().forEach(list -> send(list, "change", topic));
    }

    /** Ids of users with a stream open right now. */
    public Set<Long> connectedUserIds() {
        Set<Long> ids = new java.util.HashSet<>();
        streams.forEach((id, list) -> {
            if (!list.isEmpty()) {
                ids.add(id);
            }
        });
        return ids;
    }

    /**
     * A comment line every 25 s keeps idle streams open through proxies (Render, mobile networks)
     * and drops the streams of clients that went away.
     */
    @Scheduled(fixedDelay = 25_000)
    public void heartbeat() {
        streams.values().forEach(list -> {
            for (SseEmitter emitter : list) {
                try {
                    emitter.send(SseEmitter.event().comment("ping"));
                } catch (IOException | IllegalStateException ex) {
                    list.remove(emitter);
                }
            }
        });
        streams.entrySet().removeIf(e -> e.getValue().isEmpty());
    }

    private static void send(List<SseEmitter> list, String name, String data) {
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name(name).data(data));
            } catch (IOException | IllegalStateException ex) {
                list.remove(emitter);
            }
        }
    }

    /** Tells every open stream of this user to re-check their session. */
    public void notifyUser(Long userId) {
        List<SseEmitter> mine = streams.get(userId);
        if (mine == null || mine.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : mine) {
            try {
                emitter.send(SseEmitter.event().name("recheck").data("now"));
            } catch (IOException | IllegalStateException ex) {
                mine.remove(emitter);
            }
        }
    }
}
