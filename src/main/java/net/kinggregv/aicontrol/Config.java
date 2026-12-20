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

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The mod's only setting: whether the first-time hint was shown. Everything about the AI (what it sees, which keys
 * it may press, points, modes) is set up in the Local AI app, on its Minecraft AI page.
 */
public final class Config {
	public static final Logger LOGGER = LoggerFactory.getLogger("ai-control");
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("ai-control.json");

	/** Whether the "set it up in Local AI, J starts and stops" hint was shown once already. */
	public static boolean hintShown;

	private Config() {}

	public static void load() {
		if (!Files.exists(FILE)) return;
		try {
			JsonObject o = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
			// the old node setup in this file is ignored: the setup lives in Local AI now
			if (o.has("hint_v2_shown")) hintShown = o.get("hint_v2_shown").getAsBoolean();
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Couldn't read {}", FILE, e);
		}
	}

	public static void save() {
		JsonObject o = new JsonObject();
		o.addProperty("hint_v2_shown", hintShown);
		try {
			Files.writeString(FILE, o.toString());
		} catch (IOException e) {
			LOGGER.warn("Couldn't write {}", FILE, e);
		}
	}
}
