/*
 * Chunksmith -- a chunk pre-generator for Minecraft.
 * Copyright (C) 2025-2026 Kishku7
 *
 * Chunksmith is a fork of Chunky (https://github.com/pop4959/Chunky)
 * by pop4959 and contributors.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.kishku7.chunksmith.lod.xaero;

import com.kishku7.chunksmith.lod.CsLodChunk;
import com.kishku7.chunksmith.lod.xaero.XaeroTile.Overlay;
import com.kishku7.chunksmith.lod.xaero.XaeroTile.XaeroPixel;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds a Xaero map tile from a CSLOD chunk record. The rules mirror {@code xaero.map.MapWriter.loadPixel} for the
 * surface layer: scan down from the build ceiling, skip air and the blocks Xaero hides, collect water and the
 * translucent blocks as overlays (opacity grows by one per block of light dampening, capped at 15), and stop at the
 * first opaque block. Light is the block light in the voxel above the surface block, and the biome is read at the
 * topmost contributing voxel. All of it comes from what a CSLOD record carries (full state strings, per-voxel biome,
 * block light), so no game class is needed.
 *
 * <p>Checked against 233,728 pixels World Map itself wrote for the same world: 99.6% identical in block, height and
 * overlays. What differs is the live world having moved on since the record was made (leaf distance, kelp growth),
 * and the biome at borders, where the game blends neighbouring cells with a per-world seed we do not have.
 */
public final class XaeroTileBuilder {

    private XaeroTileBuilder() {
    }

    /**
     * Whether these chunks sit under a bedrock roof, the way the vanilla Nether does: more than half of the sampled
     * columns have bedrock as their topmost block, at y 100 or higher. A top-down scan of such a column maps the
     * ceiling, and World Map shows a roofed Nether through cave layers instead, so the surface layer is no use there.
     * A roofless Nether (a data pack that removes the roof) fails the test and is mapped like any other surface.
     */
    public static boolean isRoofed(final Iterable<CsLodChunk> chunks) {
        int columns = 0;
        int roofed = 0;
        for (CsLodChunk chunk : chunks) {
            Column column = new Column(chunk);
            for (int x = 0; x < XaeroTile.SIZE; x += 4) {
                for (int z = 0; z < XaeroTile.SIZE; z += 4) {
                    columns++;
                    for (int y = column.maxY; y >= column.minY; y--) {
                        Block block = column.block(x, y, z);
                        if (block.air) {
                            continue;
                        }
                        if (y >= 100 && block.id.equals("minecraft:bedrock")) {
                            roofed++;
                        }
                        break;
                    }
                }
            }
        }
        return columns > 0 && roofed * 2 > columns;
    }

    /** Builds the surface-layer tile for one chunk record. */
    public static XaeroTile build(final CsLodChunk chunk) {
        return build(chunk, XaeroRegionCodec.SURFACE_CAVE_START);
    }

    /**
     * Builds the tile for one chunk record at a cave layer, the way World Map draws it when the player is under a roof.
     * {@code caveStart} is the height the scan starts from (World Map uses the first solid block above the player's
     * head, at most three blocks up); it looks {@link XaeroRegionCodec#DEFAULT_CAVE_DEPTH} blocks down from there,
     * skips everything until it is through the first air, and draws the first solid block below it. Pass
     * {@link XaeroRegionCodec#SURFACE_CAVE_START} for the ordinary surface tile.
     */
    public static XaeroTile build(final CsLodChunk chunk, final int caveStart) {
        Column column = new Column(chunk);
        XaeroTile tile = new XaeroTile();
        tile.caveStart = caveStart;
        for (int x = 0; x < XaeroTile.SIZE; x++) {
            for (int z = 0; z < XaeroTile.SIZE; z++) {
                tile.pixels[x * XaeroTile.SIZE + z] = pixel(column, x, z, caveStart);
            }
        }
        return tile;
    }

    private static XaeroPixel pixel(final Column c, final int x, final int z, final int caveStart) {
        boolean cave = caveStart != XaeroRegionCodec.SURFACE_CAVE_START;
        int highY = c.maxY;
        int bottom = c.minY;
        if (cave) {
            highY = Math.min(caveStart, c.maxY);
            bottom = Math.max(c.minY, caveStart + 1 - XaeroRegionCodec.DEFAULT_CAVE_DEPTH);
        }
        // A cave scan is "under" the ceiling until it has passed through air or a fluid.
        boolean underair = !cave;
        List<Overlay> overlays = new ArrayList<>(2);
        String lastOverlayId = null;
        Block opaque = null;
        int opaqueY = bottom;
        int topH = bottom;
        int firstOverlayY = Integer.MIN_VALUE;
        int light = 0;
        for (int y = highY; y >= bottom; y--) {
            Block info = c.block(x, y, z);
            if (info.air) {
                underair = true;
                continue;
            }
            if (!underair) {
                if (info.water || info.lava) {
                    underair = true;
                } else {
                    continue;
                }
            }
            // A block holding water (waterlogged, kelp, seagrass, bubble column) is water for the map, plus
            // whatever block it also is. Xaero handles the fluid first, then the block.
            if (info.water) {
                topH = Math.max(topH, y);
                lastOverlayId = addOverlay(overlays, lastOverlayId, "minecraft:water", "minecraft:water", c.blockLight(x, y + 1, z));
                if (firstOverlayY == Integer.MIN_VALUE) {
                    firstOverlayY = y;
                }
                if (info.waterOnly) {
                    continue;
                }
            }
            if (info.invisible) {
                continue;
            }
            if (info.translucent) {
                topH = Math.max(topH, y);
                lastOverlayId = addOverlay(overlays, lastOverlayId, info.id, info.state, c.blockLight(x, y + 1, z));
                if (firstOverlayY == Integer.MIN_VALUE) {
                    firstOverlayY = y;
                }
                continue;
            }
            opaque = info;
            opaqueY = y;
            topH = Math.max(topH, y);
            light = c.blockLight(x, y + 1, z);
            break;
        }
        int height = opaque != null ? opaqueY : c.minY;
        String state = opaque != null ? opaque.state : "minecraft:air";
        String biome = c.biome(x, firstOverlayY != Integer.MIN_VALUE ? firstOverlayY : topH, z);
        return new XaeroPixel(state, height, topH, opaque != null ? light : 0, biome, overlays);
    }

    /** Adds a block to the overlay stack: a repeat of the layer above deepens it, a new kind starts a layer. */
    private static String addOverlay(final List<Overlay> overlays, final String lastId, final String id,
                                     final String state, final int light) {
        if (lastId != null && lastId.equals(id)) {
            int last = overlays.size() - 1;
            Overlay o = overlays.get(last);
            overlays.set(last, new Overlay(o.state, Math.min(15, o.opacity + 1), o.light));
            return lastId;
        }
        if (overlays.size() >= 10) {
            return lastId;
        }
        overlays.add(new Overlay(state, 1, light));
        return id;
    }

    // ---- block classification ---------------------------------------------------------------------------

    private static final class Block {
        final String state;
        final String id;
        final boolean air;
        final boolean water;
        final boolean waterOnly;
        final boolean lava;
        final boolean invisible;
        final boolean translucent;

        Block(final String state) {
            this.state = state;
            this.id = XaeroRegionCodec.idOf(state);
            boolean vanilla = id.startsWith("minecraft:");
            String path = vanilla ? id.substring(10) : id;
            this.air = vanilla && (path.equals("air") || path.equals("cave_air") || path.equals("void_air"));
            this.waterOnly = vanilla && path.equals("water");
            this.lava = vanilla && path.equals("lava");
            this.water = waterOnly || state.contains("waterlogged=true")
                    || (vanilla && (path.equals("seagrass") || path.equals("tall_seagrass") || path.equals("kelp")
                    || path.equals("kelp_plant") || path.equals("bubble_column")));
            this.invisible = vanilla && (path.equals("torch") || path.equals("short_grass")
                    || path.equals("glass") || path.equals("glass_pane")
                    || path.equals("barrier") || path.equals("light") || path.equals("structure_void")
                    || path.equals("moving_piston")
                    || path.equals("tall_grass") || path.equals("large_fern") || path.equals("tall_seagrass")
                    || path.equals("brown_mushroom") || path.equals("red_mushroom"));
            this.translucent = vanilla && (path.endsWith("_stained_glass") || path.equals("tinted_glass")
                    || path.endsWith("_stained_glass_pane")
                    || path.equals("ice") || path.equals("frosted_ice")
                    || path.equals("slime_block") || path.equals("honey_block"));
        }
    }

    // ---- reading a CsLodChunk by (x, y, z) --------------------------------------------------------------

    private static final class Column {
        private final CsLodChunk chunk;
        private final List<CsLodChunk.Section> sections;
        private final Block[] palette;
        final int minY;
        final int maxY;

        Column(final CsLodChunk chunk) {
            this.chunk = chunk;
            this.sections = chunk.getSections();
            this.palette = new Block[chunk.getBlockPalette().size()];
            this.minY = chunk.getMinSectionY() * 16;
            this.maxY = (chunk.getMinSectionY() + sections.size()) * 16 - 1;
        }

        Block block(final int x, final int y, final int z) {
            CsLodChunk.Section s = sections.get((y >> 4) - chunk.getMinSectionY());
            int index = s.getUniformBlock() >= 0 ? s.getUniformBlock()
                    : s.getBlocks()[((y & 15) << 8) | (z << 4) | x];
            Block block = palette[index];
            if (block == null) {
                block = new Block(chunk.getBlockPalette().get(index));
                palette[index] = block;
            }
            return block;
        }

        int blockLight(final int x, final int y, final int z) {
            if (y > maxY || y < minY) {
                return 0;
            }
            CsLodChunk.Section s = sections.get((y >> 4) - chunk.getMinSectionY());
            if (s.getUniformBlockLight() >= 0) {
                return s.getUniformBlockLight();
            }
            return CsLodChunk.Section.nibble(s.getBlockLight(), ((y & 15) << 8) | (z << 4) | x);
        }

        String biome(final int x, final int y, final int z) {
            int yy = Math.max(minY, Math.min(maxY, y));
            CsLodChunk.Section s = sections.get((yy >> 4) - chunk.getMinSectionY());
            int index = s.getUniformBiome() >= 0 ? s.getUniformBiome()
                    : s.getBiomes()[(((yy & 15) >> 2) << 4) | ((z >> 2) << 2) | (x >> 2)];
            List<String> biomes = chunk.getBiomePalette();
            return index >= 0 && index < biomes.size() ? biomes.get(index) : null;
        }
    }
}
