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
package net.kinggregv.aicontrol.game;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Keys and mouse from Local AI: keys held until the next answer, and things that happen once (turning the
 * mouse, clicks, a hotbar slot, snapping to an angle).
 */
public final class Input {
	public static final Input NONE = new Input();

	/** forward, back, left, right, jump, sneak, sprint, attack, use */
	public final Set<String> keys = new HashSet<>();
	public float turnYaw, turnPitch;
	public float snapYaw = Float.NaN, snapPitch = Float.NaN;
	public boolean attackClick, useClick;
	public int hotbar = -1;
	private final AtomicBoolean fresh = new AtomicBoolean(true);

	public boolean held(String key) {
		return keys.contains(key);
	}

	/** True the first time only: the one-time parts are used once. */
	public boolean takeOnce() {
		return fresh.getAndSet(false);
	}

	public static Input parse(JsonObject o) {
		Input in = new Input();
		if (o == null) return in;
		try {
			if (o.has("keys") && o.get("keys").isJsonArray()) {
				for (JsonElement e : o.getAsJsonArray("keys")) in.keys.add(e.getAsString());
			}
			if (o.has("turn") && o.get("turn").isJsonArray() && o.getAsJsonArray("turn").size() == 2) {
				in.turnYaw = clamp(o.getAsJsonArray("turn").get(0).getAsFloat(), -180, 180);
				in.turnPitch = clamp(o.getAsJsonArray("turn").get(1).getAsFloat(), -90, 90);
			}
			if (o.has("snap") && o.get("snap").isJsonArray() && o.getAsJsonArray("snap").size() == 2) {
				JsonElement y = o.getAsJsonArray("snap").get(0);
				in.snapYaw = y.isJsonNull() ? Float.NaN : clamp(y.getAsFloat(), -180, 180);
				in.snapPitch = clamp(o.getAsJsonArray("snap").get(1).getAsFloat(), -90, 90);
			}
			if (o.has("clicks") && o.get("clicks").isJsonArray()) {
				for (JsonElement e : o.getAsJsonArray("clicks")) {
					if ("attack".equals(e.getAsString())) in.attackClick = true;
					if ("use".equals(e.getAsString())) in.useClick = true;
				}
			}
			if (o.has("hotbar")) {
				int h = o.get("hotbar").getAsInt();
				in.hotbar = h >= 0 && h < 9 ? h : -1;
			}
		} catch (RuntimeException ignored) {
			// whatever came through is used
		}
		return in;
	}

	private static float clamp(float v, float lo, float hi) {
		return Float.isNaN(v) ? 0 : Math.max(lo, Math.min(hi, v));
	}
}
