/*
 * AI Control - lets a local AI play Minecraft.
 * Copyright (C) 2026 Kinggregv2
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
package net.kinggregv.aicontrol;

import com.google.gson.JsonArray;

import java.util.ArrayDeque;

/** Chat lines seen since the AI's last step (filled by the client, read by the agent on any thread). */
public final class ChatFeed {
	private static final int KEEP = 20;
	private static final ArrayDeque<String> LINES = new ArrayDeque<>();

	private ChatFeed() {}

	public static void add(String line) {
		line = line.replaceAll("\\s+", " ").trim();
		if (line.isEmpty()) return;
		if (line.length() > 256) line = line.substring(0, 256);
		synchronized (LINES) {
			if (LINES.size() >= KEEP) LINES.removeFirst();
			LINES.addLast(line);
		}
	}

	/** The lines since the last call, oldest first. */
	public static JsonArray take() {
		JsonArray out = new JsonArray();
		synchronized (LINES) {
			LINES.forEach(out::add);
			LINES.clear();
		}
		return out;
	}
}
