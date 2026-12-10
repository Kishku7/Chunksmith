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

package com.kishku7.chunksmith.lod;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Which dimensions Chunksmith builds no LOD for ({@code lodExcludedDimensions}, mod_support #57).
 *
 * <p>A comma-separated list of dimension ids. {@code overworld}, {@code nether} and {@code end} are
 * accepted for the vanilla three, any other name without a namespace is read as {@code minecraft:name},
 * and {@code none} (or nothing) excludes nothing.
 */
public final class LodDimensions {

    public static final String NONE = "none";

    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    /** The last spec parsed: the check runs once per generated chunk, and the setting rarely changes. */
    private static volatile Cached cached = new Cached(NONE, Set.of());

    private record Cached(String spec, Set<String> ids) {
    }

    private LodDimensions() {
    }

    /** The ids a spec names, or null when any part of it is not a dimension id. */
    public static Set<String> parse(String spec) {
        if (spec == null) {
            return Set.of();
        }
        String raw = spec.trim().toLowerCase(Locale.ROOT);
        // Brigadier needs quotes around a comma or a colon, and the quotes reach us. Only a matched pair is
        // removed: a value cut at a space arrives with one quote, and must be refused, not half-read.
        if (raw.length() > 1 && (raw.charAt(0) == '"' || raw.charAt(0) == '\'')
                && raw.charAt(raw.length() - 1) == raw.charAt(0)) {
            raw = raw.substring(1, raw.length() - 1).trim();
        }
        if (raw.isEmpty() || NONE.equals(raw)) {
            return Set.of();
        }
        Set<String> ids = new LinkedHashSet<>();
        for (String part : raw.split(",", -1)) {
            String name = part.trim();
            String id = switch (name) {
                case "nether" -> "minecraft:the_nether";
                case "end" -> "minecraft:the_end";
                default -> name.indexOf(':') < 0 ? "minecraft:" + name : name;
            };
            if (name.isEmpty() || NONE.equals(name) || !ID.matcher(id).matches()) {
                return null;
            }
            ids.add(id);
        }
        return ids;
    }

    /** The stored form of a spec: full ids, or {@code none}. An invalid spec also reads as {@code none}. */
    public static String normalize(String spec) {
        Set<String> ids = parse(spec);
        return ids == null || ids.isEmpty() ? NONE : String.join(",", ids);
    }

    /** Whether {@code spec} excludes the dimension with this id, such as {@code minecraft:the_nether}. */
    public static boolean excludes(String spec, String dimensionId) {
        if (spec == null || dimensionId == null) {
            return false;
        }
        Cached current = cached;
        if (!current.spec().equals(spec)) {
            Set<String> ids = parse(spec);
            current = new Cached(spec, ids == null ? Set.of() : ids);
            cached = current;
        }
        return current.ids().contains(dimensionId);
    }
}
