package com.kishku7.chunksmith.lod;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class OwnedCacheTest {

    @Test
    public void keepsAValueForTheSameOwner() {
        OwnedCache<String, String> cache = new OwnedCache<>();
        Object owner = new Object();
        cache.get(owner, "plains", key -> "first");
        assertEquals("first", cache.get(owner, "plains", key -> "second"));
    }

    @Test
    public void dropsEverythingWhenTheOwnerChanges() {
        OwnedCache<String, String> cache = new OwnedCache<>();
        cache.get(new Object(), "plains", key -> "first connection");
        assertEquals("second connection", cache.get(new Object(), "plains", key -> "second connection"));
    }
}
