package com.flipassistant.prices;

import com.google.inject.Singleton;
import lombok.extern.slf4j.Slf4j;

import javax.inject.Inject;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Polls the Wiki prices API politely: /latest by cache age, /5m and /1h just after bucket boundaries, /mapping daily. */
@Slf4j
@Singleton
public class PricePoller {

    static final int LATEST_TTL_SECONDS = 60;
    static final int BUCKET_OFFSET_SECONDS = 30;
    static final int FIVE_MIN_SECONDS = 300;
    static final int ONE_HOUR_SECONDS = 3600;
    static final int MAPPING_SECONDS = 24 * 3600;
    static final int MAPPING_RETRY_BASE_SECONDS = 60;
    static final int MAPPING_RETRY_MAX_SECONDS = 900;

    private final WikiPriceClient client;
    private final ScheduledExecutorService executor;
    private final int jitterSeconds;
    private final List<ScheduledFuture<?>> pending = new CopyOnWriteArrayList<>();
    private volatile boolean running;
    private volatile int mappingFailures;

    @Inject
    public PricePoller(WikiPriceClient client, ScheduledExecutorService executor) {
        this(client, executor, new Random());
    }

    PricePoller(WikiPriceClient client, ScheduledExecutorService executor, Random random) {
        this.client = client;
        this.executor = executor;
        this.jitterSeconds = 2 + random.nextInt(6); // fixed per instance, 2..7 s
    }

    int getJitterSeconds() {
        return jitterSeconds;
    }

    /** Seconds until the next /latest call. A missing Age is treated as a brand-new copy. */
    static long latestDelaySeconds(Integer ageSeconds, int jitterSeconds) {
        int age = ageSeconds == null ? 0 : ageSeconds;
        return Math.max(0, LATEST_TTL_SECONDS - age) + jitterSeconds;
    }

    /** Seconds from nowEpochSeconds to the next (bucket boundary + 30 s + jitter). */
    static long bucketDelaySeconds(long nowEpochSeconds, int periodSeconds, int jitterSeconds) {
        long target = (nowEpochSeconds / periodSeconds) * periodSeconds + BUCKET_OFFSET_SECONDS + jitterSeconds;
        if (target <= nowEpochSeconds) target += periodSeconds;
        return target - nowEpochSeconds;
    }

    /** Seconds to wait before retrying /mapping after the given number of consecutive failures (1 or more): 60 s, doubling, capped at 900 s. */
    static long mappingRetryDelaySeconds(int consecutiveFailures) {
        long delay = MAPPING_RETRY_BASE_SECONDS;
        for (int i = 1; i < consecutiveFailures && delay < MAPPING_RETRY_MAX_SECONDS; i++) {
            delay *= 2;
        }
        return Math.min(delay, MAPPING_RETRY_MAX_SECONDS);
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        pollMapping();
        pollLatest();
        pollBucket(false);
        pollBucket(true);
    }

    public synchronized void stop() {
        running = false;
        for (ScheduledFuture<?> f : pending) f.cancel(false);
        pending.clear();
    }

    private void schedule(Runnable task, long delaySeconds) {
        if (!running) return;
        pending.removeIf(ScheduledFuture::isDone);
        pending.add(executor.schedule(task, delaySeconds, TimeUnit.SECONDS));
    }

    private void pollMapping() {
        if (!running) return;
        client.mapping(new WikiPriceClient.Listener<Void>() {
            @Override
            public void onSuccess(Void r) {
                mappingFailures = 0;
                schedule(PricePoller.this::pollMapping, MAPPING_SECONDS);
            }

            @Override
            public void onFailure(Throwable t) {
                long delay = mappingRetryDelaySeconds(++mappingFailures);
                log.debug("mapping poll failed, retrying in {} s", delay, t);
                schedule(PricePoller.this::pollMapping, delay);
            }
        });
    }

    private void pollLatest() {
        if (!running) return;
        client.latest(new WikiPriceClient.Listener<Integer>() {
            @Override
            public void onSuccess(Integer age) {
                schedule(PricePoller.this::pollLatest, latestDelaySeconds(age, jitterSeconds));
            }

            @Override
            public void onFailure(Throwable t) {
                log.debug("latest poll failed, retrying at next tick", t);
                schedule(PricePoller.this::pollLatest, latestDelaySeconds(null, jitterSeconds));
            }
        });
    }

    private void pollBucket(boolean hour) {
        if (!running) return;
        int period = hour ? ONE_HOUR_SECONDS : FIVE_MIN_SECONDS;
        WikiPriceClient.Listener<Void> next = new WikiPriceClient.Listener<Void>() {
            @Override
            public void onSuccess(Void r) {
                reschedule();
            }

            @Override
            public void onFailure(Throwable t) {
                log.debug("{} poll failed, retrying at next tick", hour ? "1h" : "5m", t);
                reschedule();
            }

            private void reschedule() {
                long now = System.currentTimeMillis() / 1000;
                schedule(() -> pollBucket(hour), bucketDelaySeconds(now, period, jitterSeconds));
            }
        };
        if (hour) client.oneHour(next); else client.fiveMinute(next);
    }
}
