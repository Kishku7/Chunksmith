package com.kishku7.chunksmith.lod.xaero;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class XaeroPictureTest {

    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void aRewrittenRegionLosesItsPictureAndCountsAsUndrawn() throws IOException {
        Path folder = temporary.getRoot().toPath();
        Path cache = Files.createDirectory(folder.resolve("cache_7"));
        Path file = Files.createFile(folder.resolve("-2_3.zip"));
        Path picture = Files.createFile(cache.resolve("-2_3.xwmc"));
        assertEquals(List.of(), XaeroPrewarm.undrawn(folder, cache));

        XaeroTarget.outdatePicture(file.toFile(), 7);

        assertFalse(Files.exists(picture));
        assertTrue(Files.exists(cache.resolve("-2_3.xwmc.outdated")));
        assertEquals(1, XaeroPrewarm.undrawn(folder, cache).size());
    }
}
