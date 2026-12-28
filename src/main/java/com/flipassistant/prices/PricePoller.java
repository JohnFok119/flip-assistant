package com.flipassistant.prices;

import com.google.inject.Singleton;
import lombok.extern.slf4j.Slf4j;

import javax.inject.Inject;
import java.util.List;
import java.util.Random;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Polls the Wiki prices API politely: /latest by cache age, /5m and /1h (now and a day ago) just after bucket boundaries, /mapping daily. */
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
    /** Raised on every start: a download from before a stop must not schedule polls next to the new ones. */
    private volatile int run;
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
        int r = ++run;
        pollMapping(r);
        pollLatest(r);
        pollBucket(r, FIVE_MIN_SECONDS, client::fiveMinute);
        pollBucket(r, ONE_HOUR_SECONDS, client::oneHour);
        pollBucket(r, ONE_HOUR_SECONDS, client::dayAgo);
    }

    public synchronized void stop() {
        running = false;
        for (ScheduledFuture<?> f : pending) f.cancel(false);
        pending.clear();
    }

    private boolean stopped(int r) {
        return !running || r != run;
    }

    private synchronized void schedule(int r, Runnable task, long delaySeconds) {
        if (stopped(r)) return;
        pending.removeIf(ScheduledFuture::isDone);
        pending.add(executor.schedule(task, delaySeconds, TimeUnit.SECONDS));
    }

    private void pollMapping(int run) {
        if (stopped(run)) return;
        client.mapping(new WikiPriceClient.Listener<Void>() {
            @Override
            public void onSuccess(Void r) {
                mappingFailures = 0;
                schedule(run, () -> pollMapping(run), MAPPING_SECONDS);
            }

            @Override
            public void onFailure(Throwable t) {
                long delay = mappingRetryDelaySeconds(++mappingFailures);
                log.debug("mapping poll failed, retrying in {} s", delay, t);
                schedule(run, () -> pollMapping(run), delay);
            }
        });
    }

    private void pollLatest(int run) {
        if (stopped(run)) return;
        client.latest(new WikiPriceClient.Listener<Integer>() {
            @Override
            public void onSuccess(Integer age) {
                schedule(run, () -> pollLatest(run), latestDelaySeconds(age, jitterSeconds));
            }

            @Override
            public void onFailure(Throwable t) {
                log.debug("latest poll failed, retrying at next tick", t);
                schedule(run, () -> pollLatest(run), latestDelaySeconds(null, jitterSeconds));
            }
        });
    }

    private void pollBucket(int run, int period, Consumer<WikiPriceClient.Listener<Void>> feed) {
        if (stopped(run)) return;
        feed.accept(new WikiPriceClient.Listener<Void>() {
            @Override
            public void onSuccess(Void r) {
                next(period);
            }

            @Override
            public void onFailure(Throwable t) {
                log.debug("{} s bucket poll failed, retrying at the next 5m tick", period, t);
                next(FIVE_MIN_SECONDS);
            }

            private void next(int seconds) {
                long now = System.currentTimeMillis() / 1000;
                schedule(run, () -> pollBucket(run, period, feed), bucketDelaySeconds(now, seconds, jitterSeconds));
            }
        });
    }
}
