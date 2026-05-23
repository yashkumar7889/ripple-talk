package com.rippletalk.service;

import io.github.bucket4j.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class RateLimiterService {

    @Value("${rate-limit.auth.capacity:5}")
    private int authCapacity;
    @Value("${rate-limit.auth.refill-duration-seconds:60}")
    private int authRefillSeconds;

    @Value("${rate-limit.messages.capacity:100}")
    private int messageCapacity;
    @Value("${rate-limit.messages.refill-duration-seconds:60}")
    private int messageRefillSeconds;

    @Value("${rate-limit.api.capacity:200}")
    private int apiCapacity;
    @Value("${rate-limit.api.refill-duration-seconds:60}")
    private int apiRefillSeconds;

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public enum LimitType { AUTH, MESSAGE, API }

    public ConsumptionProbe tryConsume(String key, LimitType type) {
        return getBucket(key, type).tryConsumeAndReturnRemaining(1);
    }

    public boolean isRateLimited(String key, LimitType type) {
        return !tryConsume(key, type).isConsumed();
    }

    public long remainingTokens(String key, LimitType type) {
        return getBucket(key, type).getAvailableTokens();
    }

    public void reset(String key, LimitType type) {
        buckets.remove(buildKey(key, type));
    }

    private Bucket getBucket(String key, LimitType type) {
        return buckets.computeIfAbsent(buildKey(key, type), k -> newBucket(type));
    }

    private Bucket newBucket(LimitType type) {
        return switch (type) {
            case AUTH    -> build(authCapacity,    authRefillSeconds);
            case MESSAGE -> build(messageCapacity, messageRefillSeconds);
            case API     -> build(apiCapacity,     apiRefillSeconds);
        };
    }

    private Bucket build(int capacity, int refillSeconds) {
        Bandwidth limit = Bandwidth.builder()
                .capacity(capacity)
                .refillGreedy(capacity, Duration.ofSeconds(refillSeconds))
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    private String buildKey(String key, LimitType type) {
        return "rl:" + type.name().toLowerCase() + ":" + key;
    }
}
