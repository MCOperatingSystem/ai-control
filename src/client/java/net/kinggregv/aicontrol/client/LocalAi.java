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
package net.kinggregv.aicontrol.client;

import java.io.File;
import java.util.List;
import net.kinggregv.aicontrol.Config;

/** Opens the Local AI app on its Minecraft AI page (K, /aicontrol, or the button in Mod Menu). */
public final class LocalAi {
	private LocalAi() {}

	/** Starts Local AI and says what happened, in a short line for the screen. */
	public static String open() {
		for (List<String> cmd : List.of(List.of("mcos-local-ai", "--minecraft"), List.of("/usr/bin/mcos-local-ai", "--minecraft"))) {
			try {
				new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD)
					.directory(new File(System.getProperty("user.home"))).start();
				return "Opening Local AI: set up the AI on its Minecraft AI page.";
			} catch (Exception e) {
				Config.LOGGER.debug("Couldn't start {}", cmd, e);
			}
		}
		return "Local AI isn't installed: get it from the MCOS Store, then set up the AI on its Minecraft AI page.";
	}
}
