package edu.college.advisor.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Simple in-memory limit on agent requests per student per minute (keeps LLM cost bounded). */
@Component
public class ChatRateLimiter {

    private final int perMinute;
    private final Map<String, Deque<Long>> calls = new ConcurrentHashMap<>();

    public ChatRateLimiter(@Value("${advisor.chat.rate-limit-per-minute}") int perMinute) {
        this.perMinute = perMinute;
    }

    public boolean tryAcquire(String studentId) {
        long now = System.currentTimeMillis();
        Deque<Long> q = calls.computeIfAbsent(studentId, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > 60_000) q.pollFirst();
            if (q.size() >= perMinute) return false;
            q.addLast(now);
            return true;
        }
    }
}
