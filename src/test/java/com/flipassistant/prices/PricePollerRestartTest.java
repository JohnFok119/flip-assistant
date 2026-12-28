package com.flipassistant.prices;

import com.google.gson.Gson;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Delayed;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Turning the plugin off and on while downloads are still running must not leave a second set of polls behind. */
public class PricePollerRestartTest {

    private static final int FEEDS = 5; // mapping, latest, 5m, 1h, 1h of a day ago

    private final CountDownLatch release = new CountDownLatch(1);
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private volatile boolean hourFails;
    private ScheduledThreadPoolExecutor executor;
    private OkHttpClient http;
    private PricePoller poller;

    @Before
    public void setUp() {
        executor = new ScheduledThreadPoolExecutor(1);
        executor.setRemoveOnCancelPolicy(true);
        http = new OkHttpClient.Builder().addInterceptor(chain -> {
            String path = chain.request().url().encodedPath();
            asked.add(path);
            try {
                if (!release.await(10, TimeUnit.SECONDS)) throw new IOException("never released");
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
            if (hourFails && path.endsWith("/1h")) throw new IOException("down");
            String body = path.endsWith("/mapping") ? "[]" : "{\"timestamp\":1,\"data\":{}}";
            return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(ResponseBody.create(MediaType.get("application/json"), body)).build();
        }).build();
        http.dispatcher().setMaxRequestsPerHost(64);
        poller = new PricePoller(new WikiPriceClient(http, new Gson(), new PriceStore()), executor);
    }

    @After
    public void tearDown() {
        poller.stop();
        executor.shutdownNow();
        http.dispatcher().executorService().shutdownNow();
    }

    /** Waits until all the downloads are running, lets them finish, then waits for their callbacks. */
    private void finishDownloads(int expected) throws Exception {
        waitFor(() -> asked.size() == expected);
        release.countDown();
        waitFor(() -> http.dispatcher().runningCallsCount() == 0);
    }

    private static void waitFor(BooleanSupplier done) throws Exception {
        long end = System.currentTimeMillis() + 10_000;
        while (!done.getAsBoolean()) {
            assertTrue("timeout", System.currentTimeMillis() < end);
            TimeUnit.MILLISECONDS.sleep(10);
        }
    }

    @Test
    public void quickTogglesKeepOnePollPerFeed() throws Exception {
        poller.start();
        for (int i = 0; i < 3; i++) {
            poller.stop();
            poller.start();
        }
        finishDownloads(4 * FEEDS);
        assertEquals(FEEDS, executor.getQueue().size());
    }

    @Test
    public void stopLeavesNothingScheduled() throws Exception {
        poller.start();
        poller.stop();
        finishDownloads(FEEDS);
        assertEquals(0, executor.getQueue().size());
    }

    @Test
    public void aFailedHourlyPollIsRetriedWithinMinutes() throws Exception {
        hourFails = true;
        poller.start();
        finishDownloads(FEEDS);
        // everything but the daily /mapping is due within about five minutes
        long soon = executor.getQueue().stream()
                .filter(r -> ((Delayed) r).getDelay(TimeUnit.SECONDS) <= 340).count();
        assertEquals(FEEDS - 1, soon);
    }
}
