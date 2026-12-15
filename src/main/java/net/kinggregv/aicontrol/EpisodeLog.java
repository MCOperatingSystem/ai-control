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
import com.google.gson.JsonObject;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The mod's own record of every session: one JSON line per step (what the player saw and did) and per
 * reward, in .minecraft/ai-control/sessions/. Training data stays even if the Local AI app missed a call.
 */
public final class EpisodeLog implements AutoCloseable {
	private static final Gson GSON = new Gson();
	private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "ai-control log");
		t.setDaemon(true);
		return t;
	});

	private BufferedWriter out;

	public EpisodeLog(String mode) {
		Path dir = FabricLoader.getInstance().getGameDir().resolve("ai-control").resolve("sessions");
		String name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + "_" + mode + ".jsonl";
		IO.execute(() -> {
			try {
				Files.createDirectories(dir);
				out = Files.newBufferedWriter(dir.resolve(name), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
			} catch (IOException e) {
				Config.LOGGER.warn("Couldn't open the session log in {}", dir, e);
			}
		});
	}

	public void write(String type, JsonObject data) {
		data.addProperty("type", type);
		data.addProperty("time", System.currentTimeMillis());
		String line = GSON.toJson(data);
		IO.execute(() -> {
			if (out == null) return;
			try {
				out.write(line);
				out.newLine();
				out.flush();
			} catch (IOException e) {
				Config.LOGGER.warn("Couldn't write the session log", e);
			}
		});
	}

	@Override
	public void close() {
		IO.execute(() -> {
			try {
				if (out != null) out.close();
			} catch (IOException ignored) {
				// nothing to do
			}
			out = null;
		});
	}
}
