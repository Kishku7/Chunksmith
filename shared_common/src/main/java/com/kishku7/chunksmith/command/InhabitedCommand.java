/*
 * Chunksmith -- a chunk pre-generator for Minecraft.
 * Copyright (C) 2025-2026 Kishku7
 * Copyright (C) pop4959 and contributors.
 *
 * This file is derived from Chunky (https://github.com/pop4959/Chunky).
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

package com.kishku7.chunksmith.command;

import com.kishku7.chunksmith.Chunksmith;
import com.kishku7.chunksmith.platform.Sender;
import com.kishku7.chunksmith.util.Formatting;
import com.kishku7.chunksmith.util.Input;
import com.kishku7.chunksmith.util.TranslationKey;

import java.util.List;
import java.util.Optional;

/**
 * {@code /cs inhabited <ticks|off>}: limits {@code /cs trim} to chunks players have spent at most this long in.
 * The setting lasts until it is cleared with {@code off} or the server restarts.
 */
public class InhabitedCommand implements ChunksmithCommand {
    private final Chunksmith chunky;

    public InhabitedCommand(Chunksmith chunky) {
        this.chunky = chunky;
    }

    /** Parses the argument: empty = invalid, {@code Optional.of(empty)} = off, otherwise the tick limit. */
    static Optional<Optional<Integer>> parse(String input) {
        if (input == null) {
            return Optional.empty();
        }
        String lower = input.toLowerCase();
        if (lower.equals("off") || lower.equals("none") || lower.equals("clear")) {
            return Optional.of(Optional.empty());
        }
        return Input.tryIntegerSuffixed(input).filter(t -> t >= 0).map(Optional::of);
    }

    @Override
    public void execute(Sender sender, CommandArguments arguments) {
        Optional<Optional<Integer>> parsed = parse(arguments.next().orElse(null));
        if (parsed.isEmpty()) {
            sender.sendMessage(TranslationKey.HELP_INHABITED);
            return;
        }
        if (parsed.get().isPresent()) {
            chunky.setInhabitedFilter(parsed.get().get());
            sender.sendMessagePrefixed(TranslationKey.FORMAT_INHABITED, Formatting.number(parsed.get().get()));
        } else {
            chunky.setInhabitedFilter(null);
            sender.sendMessagePrefixed(TranslationKey.FORMAT_INHABITED_OFF);
        }
    }

    @Override
    public List<String> suggestions(CommandArguments arguments) {
        return arguments.size() <= 1 ? List.of("0", "off") : List.of();
    }
}
