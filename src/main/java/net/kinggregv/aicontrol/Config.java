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

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.kinggregv.aicontrol.graph.Graph;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Settings and the node setup, in config/ai-control.json. */
public final class Config {
	public static final Logger LOGGER = LoggerFactory.getLogger("ai-control");
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("ai-control.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public enum Mode {
		TAKE_OVER("take_over", "Take over me"),
		BOT("bot", "Own bot player"),
		WATCH("watch", "Watch & learn");

		public final String key;
		public final String label;

		Mode(String key, String label) {
			this.key = key;
			this.label = label;
		}

		public Mode next() {
			return values()[(ordinal() + 1) % values().length];
		}

		static Mode byKey(String k) {
			for (Mode m : values()) if (m.key.equals(k)) return m;
			return TAKE_OVER;
		}
	}

	public static Mode mode = Mode.TAKE_OVER;
	/** What the AI should try to do, in plain words (optional). */
	public static String goal = "";
	/** Ticks between two questions to the AI (20 = once a second). */
	public static int stepTicks = 20;
	public static String botName = "AI";
	/** Whether the "press K / J" hint was shown once already. */
	public static boolean hintShown;
	public static Graph graph = Graph.defaults();

	private Config() {}

	public static void load() {
		if (!Files.exists(FILE)) {
			save();
			return;
		}
		try {
			JsonObject o = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
			if (o.has("mode")) mode = Mode.byKey(o.get("mode").getAsString());
			if (o.has("goal")) goal = o.get("goal").getAsString();
			if (o.has("step_ticks")) stepTicks = Math.max(5, Math.min(200, o.get("step_ticks").getAsInt()));
			if (o.has("bot_name")) botName = o.get("bot_name").getAsString();
			if (o.has("hint_shown")) hintShown = o.get("hint_shown").getAsBoolean();
			if (o.has("graph")) graph = Graph.fromJson(o.getAsJsonObject("graph"));
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Couldn't read {}, using defaults", FILE, e);
		}
	}

	public static void save() {
		JsonObject o = new JsonObject();
		o.addProperty("mode", mode.key);
		o.addProperty("goal", goal);
		o.addProperty("step_ticks", stepTicks);
		o.addProperty("bot_name", botName);
		o.addProperty("hint_shown", hintShown);
		o.add("graph", graph.toJson());
		try {
			Files.writeString(FILE, GSON.toJson(o));
		} catch (IOException e) {
			LOGGER.warn("Couldn't write {}", FILE, e);
		}
	}
}
