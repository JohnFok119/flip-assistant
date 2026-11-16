package com.flipassistant.prices;

import com.google.gson.Gson;
import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

public class WikiPricesTest {

    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private String age;
    private long nowMs = 1_000_000L;
    private PriceStore store;
    private WikiPriceClient wiki;

    private static String fixture(String name) throws IOException {
        try (InputStream in = WikiPricesTest.class.getResourceAsStream("/wiki/" + name)) {
            assertNotNull(name, in);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    @Before
    public void setUp() {
        Interceptor fake = chain -> {
            Request req = chain.request();
            requests.add(req);
            String path = req.url().encodedPath();
            String file;
            if (path.endsWith("/latest")) file = "latest.json";
            else if (path.endsWith("/mapping")) file = "mapping.json";
            else if (path.endsWith("/5m")) file = "5m.json";
            else if (path.endsWith("/1h")) file = "1h.json";
            else if (path.endsWith("/timeseries")) file = "timeseries_2_5m.json";
            else throw new IOException("unexpected " + path);
            Response.Builder b = new Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(ResponseBody.create(MediaType.get("application/json"), fixture(file)));
            if (age != null) b.header("Age", age);
            return b.build();
        };
        OkHttpClient http = new OkHttpClient.Builder().addInterceptor(fake).build();
        store = new PriceStore();
        wiki = new WikiPriceClient(http, new Gson(), store, () -> nowMs);
    }

    private static final class Await<T> implements WikiPriceClient.Listener<T> {
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<T> result = new AtomicReference<>();
        final AtomicReference<Throwable> error = new AtomicReference<>();

        public void onSuccess(T r) {
            result.set(r);
            latch.countDown();
        }

        public void onFailure(Throwable t) {
            error.set(t);
            latch.countDown();
        }

        T get() throws Exception {
            assertTrue("timeout", latch.await(5, TimeUnit.SECONDS));
            if (error.get() != null) throw new AssertionError(error.get());
            return result.get();
        }
    }

    private void assertAllUserAgent() {
        assertFalse(requests.isEmpty());
        for (Request r : requests) {
            assertEquals("Flip Assistant RuneLite plugin (github.com/JohnFok119)", r.header("User-Agent"));
        }
    }

    @Test
    public void latestParsesAndReadsAge() throws Exception {
        age = "45";
        Await<Integer> a = new Await<>();
        wiki.latest(a);
        assertEquals(Integer.valueOf(45), a.get());
        PriceStore.Latest l = store.getLatest(2);
        assertEquals(Integer.valueOf(208), l.high);
        assertEquals(Long.valueOf(1793147314L), l.highTime);
        assertEquals(Integer.valueOf(202), l.low);
        assertEquals(Long.valueOf(1793147326L), l.lowTime);
        assertAllUserAgent();
    }

    @Test
    public void latestWithoutAgeHeaderGivesNull() throws Exception {
        Await<Integer> a = new Await<>();
        wiki.latest(a);
        assertNull(a.get());
    }

    @Test
    public void mappingParsesWithAbsentLimit() throws Exception {
        Await<Void> a = new Await<>();
        wiki.mapping(a);
        a.get();
        assertEquals(20, store.getAllMappings().size());
        PriceStore.ItemMapping m = store.getMapping(10344);
        assertEquals("3rd Age amulet", m.name);
        assertTrue(m.members);
        assertEquals(Integer.valueOf(8), m.limit);
        assertEquals(50500, m.value);
        assertEquals(30300, m.highalch);
        assertEquals(20200, m.lowalch);
        assertEquals("3rd Age amulet.png", m.icon);
        assertNull(store.getMapping(28226).limit);
        assertAllUserAgent();
    }

    @Test
    public void fiveMinuteParsesWithNullPrice() throws Exception {
        Await<Void> a = new Await<>();
        wiki.fiveMinute(a);
        a.get();
        PriceStore.Bucket b = store.getFiveMinute(2);
        assertEquals(1793146800L, b.timestamp);
        assertEquals(Integer.valueOf(204), b.avgHighPrice);
        assertEquals(61694, b.highPriceVolume);
        assertEquals(Integer.valueOf(195), b.avgLowPrice);
        assertEquals(78707, b.lowPriceVolume);
        PriceStore.Bucket n = store.getFiveMinute(6);
        assertNull(n.avgHighPrice);
        assertEquals(0, n.highPriceVolume);
        assertEquals(Integer.valueOf(181015), n.avgLowPrice);
        assertAllUserAgent();
    }

    @Test
    public void oneHourParses() throws Exception {
        Await<Void> a = new Await<>();
        wiki.oneHour(a);
        a.get();
        PriceStore.Bucket b = store.getOneHour(2);
        assertEquals(1793138400L, b.timestamp);
        assertEquals(Integer.valueOf(204), b.avgHighPrice);
        assertEquals(831711, b.highPriceVolume);
        assertEquals(Integer.valueOf(199), b.avgLowPrice);
        assertEquals(624538, b.lowPriceVolume);
        assertNull(store.getFiveMinute(2));
        assertAllUserAgent();
    }

    @Test
    public void timeseriesParsesAndCachesFor60Seconds() throws Exception {
        Await<List<WikiPriceClient.TimeseriesPoint>> a = new Await<>();
        wiki.timeseries(2, "5m", a);
        List<WikiPriceClient.TimeseriesPoint> pts = a.get();
        assertFalse(pts.isEmpty());
        assertEquals(1793036700L, pts.get(0).timestamp);
        assertEquals(Integer.valueOf(209), pts.get(0).avgHighPrice);
        assertEquals(61633, pts.get(0).highPriceVolume);
        assertEquals(1, requests.size());
        assertEquals("2", requests.get(0).url().queryParameter("id"));
        assertEquals("5m", requests.get(0).url().queryParameter("timestep"));

        nowMs += 59_000;
        Await<List<WikiPriceClient.TimeseriesPoint>> b = new Await<>();
        wiki.timeseries(2, "5m", b);
        assertEquals(pts.size(), b.get().size());
        assertEquals("cache hit makes no second request", 1, requests.size());

        Await<List<WikiPriceClient.TimeseriesPoint>> other = new Await<>();
        wiki.timeseries(2, "1h", other);
        other.get();
        assertEquals("different timestep is a different key", 2, requests.size());

        nowMs += 2_000;
        Await<List<WikiPriceClient.TimeseriesPoint>> c = new Await<>();
        wiki.timeseries(2, "5m", c);
        c.get();
        assertEquals("expired entry refetches", 3, requests.size());
        assertAllUserAgent();
    }

    @Test
    public void latestDelayMaths() {
        assertEquals(64, PricePoller.latestDelaySeconds(0, 4));
        assertEquals(19, PricePoller.latestDelaySeconds(45, 4));
        assertEquals(4, PricePoller.latestDelaySeconds(90, 4));
        assertEquals(64, PricePoller.latestDelaySeconds(null, 4));
    }

    @Test
    public void bucketAlignmentMaths() {
        long boundary = 300_000L; // divisible by 300
        assertEquals(33, PricePoller.bucketDelaySeconds(boundary, 300, 3));
        assertEquals(10, PricePoller.bucketDelaySeconds(boundary + 23, 300, 3));
        // past boundary + 30 + jitter already: wait for the next bucket
        assertEquals(299, PricePoller.bucketDelaySeconds(boundary + 34, 300, 3));
        // just before the next boundary
        assertEquals(1 + 33, PricePoller.bucketDelaySeconds(boundary + 299, 300, 3));
        long hour = 3600L * 50;
        assertEquals(35, PricePoller.bucketDelaySeconds(hour, 3600, 5));
        assertEquals(3600 - 100 + 35, PricePoller.bucketDelaySeconds(hour + 100, 3600, 5));
    }

    @Test
    public void jitterIsInRange() {
        for (int i = 0; i < 100; i++) {
            PricePoller p = new PricePoller(wiki, null, new Random(i));
            assertTrue(p.getJitterSeconds() >= 2 && p.getJitterSeconds() <= 7);
        }
    }
}
