package com.gces.placementcell.security;

import com.gces.placementcell.service.AccountNoticeMailer;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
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
