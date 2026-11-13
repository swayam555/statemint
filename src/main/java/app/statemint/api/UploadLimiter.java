package app.statemint.api;

import app.statemint.config.StatemintProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** At most N statement parses per client per minute (each one may call a paid AI API). */
@Component
public class UploadLimiter {
    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();
    private final int perMinute;

    public UploadLimiter(StatemintProperties props) {
        this.perMinute = props.parsesPerMinute();
    }

    /** @return 0 when allowed, else seconds to wait. */
    public long acquire(String client) {
        long now = System.currentTimeMillis();
        Deque<Long> q = hits.computeIfAbsent(client, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() >= 60_000) q.pollFirst();
            if (q.size() >= perMinute) return Math.max(1, (60_000 - (now - q.peekFirst()) + 999) / 1000);
            q.addLast(now);
        }
        if (hits.size() > 10_000) hits.entrySet().removeIf(e -> e.getValue().isEmpty());
        return 0;
    }
}
