package com.kishku7.chunksmith.lod.xaero;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class XaeroPurgeQueueTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private static final class FakeMap implements XaeroPurgeQueue.MapState {
        final AtomicReference<String> key = new AtomicReference<>();
        final AtomicInteger purges = new AtomicInteger();

        @Override
        public String readyKey() {
            return key.get();
        }

        @Override
        public int purge(final String dimension) {
            purges.incrementAndGet();
            return 7;
        }
    }

    @Test
    public void waitsForTheMapThenRunsOnce() throws Exception {
        FakeMap map = new FakeMap();
        XaeroPurgeQueue queue = new XaeroPurgeQueue(map, 50L, 5000L, 5L);
        Path dir = folder.getRoot().toPath().resolve("minecraft_overworld");
        CountDownLatch done = new CountDownLatch(1);
        AtomicInteger touched = new AtomicInteger();
        queue.request("minecraft_overworld", dir, () -> true, count -> {
            touched.set(count);
            done.countDown();
        });
        Thread.sleep(100L);
        assertEquals("not run while the map is not ready", 0, map.purges.get());
        assertTrue(queue.pending("minecraft_overworld"));
        assertTrue(XaeroPurgeQueue.owed(dir));
        map.key.set("world|mw");
        assertTrue(done.await(3, TimeUnit.SECONDS));
        assertEquals(7, touched.get());
        assertEquals(1, map.purges.get());
        assertFalse(queue.pending("minecraft_overworld"));
        assertFalse(XaeroPurgeQueue.owed(dir));
    }

    @Test
    public void leavingFirstKeepsTheDebt() throws Exception {
        FakeMap map = new FakeMap();
        XaeroPurgeQueue queue = new XaeroPurgeQueue(map, 50L, 5000L, 5L);
        Path dir = folder.getRoot().toPath().resolve("minecraft_the_nether");
        AtomicBoolean connected = new AtomicBoolean(true);
        queue.request("minecraft_the_nether", dir, connected::get, count -> { });
        connected.set(false);
        for (int i = 0; i < 200 && queue.pending("minecraft_the_nether"); i++) {
            Thread.sleep(5L);
        }
        assertFalse(queue.pending("minecraft_the_nether"));
        assertTrue(XaeroPurgeQueue.owed(dir));
        assertEquals(0, map.purges.get());
    }
}
