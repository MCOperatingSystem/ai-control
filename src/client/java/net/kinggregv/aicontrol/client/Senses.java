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

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;
import net.kinggregv.aicontrol.Config;
import net.kinggregv.aicontrol.graph.NodeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.client.sounds.WeighedSoundEvents;

/** The client-only inputs: a small picture of the screen, and the sounds you hear. */
final class Senses implements SoundEventListener {
	private static final int SHOT_WIDTH = 256;
	private static final ExecutorService ENCODE = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "ai-control screen");
		t.setDaemon(true);
		return t;
	});

	private final Deque<JsonObject> sounds = new ArrayDeque<>();
	private volatile String screenPng;
	private volatile boolean capturing;
	private boolean listening;
	private int ticks;

	void start(Minecraft mc, Set<NodeType> inputs) {
		if (inputs.contains(NodeType.IN_SOUND) && !listening) {
			mc.getSoundManager().addListener(this);
			listening = true;
		}
	}

	void stop(Minecraft mc) {
		if (listening) mc.getSoundManager().removeListener(this);
		listening = false;
		synchronized (sounds) {
			sounds.clear();
		}
		screenPng = null;
	}

	/** Takes a new screen picture now and then (a little more often than the AI is asked). */
	void tick(Minecraft mc, Set<NodeType> inputs) {
		if (!inputs.contains(NodeType.IN_SCREEN) || capturing) return;
		if (ticks++ % Math.max(5, Config.stepTicks / 2) != 0) return;
		capturing = true;
		try {
			Screenshot.takeScreenshot(Compat.mainTarget(mc), image -> {
				try {
					int w = image.getWidth(), h = image.getHeight();
					int sw = Math.min(SHOT_WIDTH, w), sh = Math.max(1, h * sw / w);
					int[] px = new int[sw * sh];
					for (int y = 0; y < sh; y++) {
						for (int x = 0; x < sw; x++) px[y * sw + x] = image.getPixel(x * w / sw, y * h / sh);
					}
					ENCODE.execute(() -> encode(px, sw, sh));
				} finally {
					image.close();
				}
			});
		} catch (RuntimeException e) {
			capturing = false;
			Config.LOGGER.debug("Screen capture failed", e);
		}
	}

	private void encode(int[] argb, int w, int h) {
		try {
			BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
			img.setRGB(0, 0, w, h, argb, 0, w);
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(img, "png", out);
			screenPng = Base64.getEncoder().encodeToString(out.toByteArray());
		} catch (Exception e) {
			Config.LOGGER.debug("Couldn't encode the screen picture", e);
		} finally {
			capturing = false;
		}
	}

	//? if >=26.4 {
	/*@Override
	public void onPlaySound(SoundInstance sound, WeighedSoundEvents events, float range, boolean bypassesPause) {
	*///?} else {
	@Override
	public void onPlaySound(SoundInstance sound, WeighedSoundEvents events, float range) {
	//?}
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return;
		JsonObject o = new JsonObject();
		String id = sound.getIdentifier().toString();
		o.addProperty("id", id.startsWith("minecraft:") ? id.substring(10) : id);
		if (!sound.isRelative()) {
			double dx = sound.getX() - p.getX(), dy = sound.getY() - p.getY(), dz = sound.getZ() - p.getZ();
			o.addProperty("dx", Math.round(dx));
			o.addProperty("dy", Math.round(dy));
			o.addProperty("dz", Math.round(dz));
			o.addProperty("distance", Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz)));
		}
		synchronized (sounds) {
			sounds.addLast(o);
			while (sounds.size() > 16) sounds.removeFirst();
		}
	}

	/** The parts of the observation only the client knows. */
	JsonObject extras(Set<NodeType> inputs) {
		JsonObject o = new JsonObject();
		if (inputs.contains(NodeType.IN_SOUND)) {
			JsonArray a = new JsonArray();
			synchronized (sounds) {
				sounds.forEach(a::add);
				sounds.clear();
			}
			o.add("sounds", a);
		}
		String png = screenPng;
		if (inputs.contains(NodeType.IN_SCREEN) && png != null) {
			JsonObject s = new JsonObject();
			s.addProperty("format", "png");
			s.addProperty("base64", png);
			o.add("screen", s);
		}
		return o;
	}
}
