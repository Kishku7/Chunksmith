package com.kishku7.chunksmith.lod.xaero;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class XaeroDrawQueueTest {

    private static final class FakeMap implements XaeroDrawQueue.MapView {
        final List<int[]> files = new ArrayList<>();
        final Set<String> pictures = new HashSet<>();
        final List<String> asked = new ArrayList<>();
        boolean accepts = true;

        FakeMap(final int count) {
            for (int x = count - 1; x >= 0; x--) {
                files.add(new int[] {x, 0});
            }
        }

        @Override
        public List<int[]> undrawn() {
            return files.stream().filter(r -> !drawn(r[0], r[1])).toList();
        }

        @Override
        public boolean drawn(final int regionX, final int regionZ) {
            return pictures.contains(regionX + "_" + regionZ);
        }

        @Override
        public boolean request(final int regionX, final int regionZ) {
            asked.add(regionX + "_" + regionZ);
            return accepts;
        }
    }

    private static XaeroDrawQueue opened() {
        XaeroDrawQueue queue = new XaeroDrawQueue();
        queue.open("world");
        return queue;
    }

    @Test
    public void asksForTheNearestFirstAFewAtATime() throws Exception {
        FakeMap map = new FakeMap(5);
        XaeroDrawQueue queue = opened();
        assertEquals(5, queue.step(map, 0L, 0.0, 0.0, true));
        assertEquals(List.of("0_0", "1_0", "2_0"), map.asked);
        map.pictures.add("1_0");
        queue.step(map, 1L, 0.0, 0.0, true);
        assertEquals(List.of("0_0", "1_0", "2_0", "3_0"), map.asked);
        assertEquals(1, queue.drawn());
    }

    @Test
    public void givesUpOnARegionAndTriesItOnlyAFewTimes() throws Exception {
        FakeMap map = new FakeMap(1);
        XaeroDrawQueue queue = opened();
        for (int i = 0; i < 10; i++) {
            queue.step(map, i * (XaeroDrawQueue.GIVE_UP_MILLIS + 1L), 0.0, 0.0, true);
        }
        assertEquals(XaeroDrawQueue.TRIES, map.asked.size());
        assertEquals(XaeroDrawQueue.TRIES, queue.gaveUp());
    }

    @Test
    public void triesAChangedRegionAgain() throws Exception {
        FakeMap map = new FakeMap(1);
        map.accepts = false;
        XaeroDrawQueue queue = opened();
        for (int i = 0; i < 10; i++) {
            queue.step(map, i * XaeroDrawQueue.RESCAN_MILLIS, 0.0, 0.0, true);
        }
        assertEquals(XaeroDrawQueue.TRIES, map.asked.size());
        queue.forget(0, 0);
        queue.step(map, 100 * XaeroDrawQueue.RESCAN_MILLIS, 0.0, 0.0, true);
        assertEquals(XaeroDrawQueue.TRIES + 1, map.asked.size());
    }

    @Test
    public void startsNothingWhileToldNotTo() throws Exception {
        FakeMap map = new FakeMap(2);
        XaeroDrawQueue queue = opened();
        queue.step(map, 0L, 0.0, 0.0, false);
        assertEquals(List.of(), map.asked);
        queue.step(map, 1L, 0.0, 0.0, true);
        assertEquals(2, map.asked.size());
    }

    @Test
    public void dropsQueuedWorkWhenAnotherWorldOpens() throws Exception {
        FakeMap map = new FakeMap(5);
        XaeroDrawQueue queue = opened();
        queue.step(map, 0L, 0.0, 0.0, true);
        queue.open("elsewhere");
        assertEquals(0, queue.waiting());
    }
}
