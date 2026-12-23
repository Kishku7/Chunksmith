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

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * A cache of values that belong to one owner, such as registry entries. It empties itself when asked on behalf
 * of a different owner, because the old values mean nothing to the new one.
 */
public final class OwnedCache<K, V> {

    private final Map<K, V> values = new HashMap<>();
    private Object owner;

    /** The value for the key under this owner, made on first request. Owners are compared by identity. */
    public synchronized V get(final Object currentOwner, final K key, final Function<? super K, ? extends V> make) {
        if (currentOwner != owner) {
            values.clear();
            owner = currentOwner;
        }
        return values.computeIfAbsent(key, make);
    }
}
