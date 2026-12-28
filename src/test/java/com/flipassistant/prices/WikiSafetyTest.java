package com.flipassistant.prices;

import com.google.gson.Gson;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.Assert.*;

/** What the Wiki sends is not trusted as markup, and the day-old prices stay apart from the current ones. */
public class WikiSafetyTest {

    private final PriceStore store = new PriceStore();
    private volatile HttpUrl asked;

    private void call(String body, long nowMs, Consumer<WikiPriceClientCall> action) throws Exception {
        OkHttpClient http = new OkHttpClient.Builder().addInterceptor(chain -> {
            asked = chain.request().url();
            return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(ResponseBody.create(MediaType.get("application/json"), body)).build();
        }).build();
        WikiPriceClientCall c = new WikiPriceClientCall(new WikiPriceClient(http, new Gson(), store, () -> nowMs));
        action.accept(c);
        assertTrue("timeout", c.done.await(5, TimeUnit.SECONDS));
        assertNull(c.error);
    }

    private static final class WikiPriceClientCall implements WikiPriceClient.Listener<Void> {
        final WikiPriceClient client;
        final CountDownLatch done = new CountDownLatch(1);
        volatile Throwable error;

        WikiPriceClientCall(WikiPriceClient client) {
            this.client = client;
        }

        @Override
        public void onSuccess(Void r) {
            done.countDown();
        }

        @Override
        public void onFailure(Throwable t) {
            error = t;
            done.countDown();
        }
    }

    @Test
    public void itemNamesCannotCarryHtml() throws Exception {
        String name = "<html><img src='http://127.0.0.1/x.png'>Axe";
        call("[{\"id\":2,\"name\":" + new Gson().toJson(name) + "},{\"id\":3},{\"id\":4,\"name\":\"Top hat & monocle (p++)\"}]",
                0, c -> c.client.mapping(c));
        assertEquals("htmlimg src='http://127.0.0.1/x.png'Axe", store.getMapping(2).name);
        assertNull(store.getMapping(3).name);
        assertEquals("Top hat & monocle (p++)", store.getMapping(4).name);
    }

    @Test
    public void dayAgoAsksForTheHourThatStartedADayAgo() throws Exception {
        long now = 1_800_001_234L;
        call("{\"timestamp\":1799913600,\"data\":{\"2\":{\"avgHighPrice\":10,\"highPriceVolume\":1,"
                + "\"avgLowPrice\":9,\"lowPriceVolume\":1}}}", now * 1000, c -> c.client.dayAgo(c));
        assertEquals("/api/v1/osrs/1h", asked.encodedPath());
        assertEquals(String.valueOf(now / 3600 * 3600 - 24 * 3600), asked.queryParameter("timestamp"));
        assertEquals(Integer.valueOf(10), store.getDayAgo(2).avgHighPrice);
        assertNull(store.getOneHour(2));
        assertFalse(store.ready());
    }
}
