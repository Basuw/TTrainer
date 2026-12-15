package fr.ttrainer.account;

import fr.ttrainer.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Limite les essais par fenêtre de 15 minutes. En mémoire : suffisant tant qu'il n'y a qu'un serveur. */
@Component
public class RateLimiter {
    private static final long WINDOW_MS = 15 * 60 * 1000;

    private record Window(long startedAt, int count) {}

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    RateLimiter(Clock clock) { this.clock = clock; }

    public void hit(String key, int max) {
        long now = clock.millis();
        if (windows.size() > 10_000) windows.values().removeIf(w -> now - w.startedAt > WINDOW_MS);
        Window window = windows.compute(key, (k, w) ->
                w == null || now - w.startedAt > WINDOW_MS ? new Window(now, 1) : new Window(w.startedAt, w.count + 1));
        if (window.count > max) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Trop d'essais. Réessaie dans 15 minutes.");
        }
    }

    void reset(String key) { windows.remove(key); }
}
