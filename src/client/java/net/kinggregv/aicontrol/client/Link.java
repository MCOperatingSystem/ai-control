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
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.kinggregv.aicontrol.Bridge;
import net.kinggregv.aicontrol.ChatFeed;
import net.kinggregv.aicontrol.bot.BotDriver;
import net.kinggregv.aicontrol.game.Events;
import net.kinggregv.aicontrol.game.Input;
import net.kinggregv.aicontrol.game.Observer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.util.Mth;

/**
 * The link to the Local AI app. Every tick it sends what happened in the game, your keys and mouse and (only when
 * Local AI asks) what the game shows, and it presses the keys and moves the mouse Local AI sends back. Nothing is
 * decided here: what the AI sees, which keys it may press, the points, the modes and start/stop are all set up in
 * Local AI's Minecraft AI page.
 */
final class Link {
	private static final long RETRY_MS = 3000;

	private final String id = UUID.randomUUID().toString();
	private final String mcVersion = FabricLoader.getInstance().getModContainer("minecraft")
		.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("");
	private final Bridge bridge = new Bridge();
	private final TakeOver takeOver = new TakeOver();
	private final Senses senses = new Senses();

	// collected between two packets (client thread)
	private int ticks;
	private final List<JsonObject> events = new ArrayList<>();
	private final Events tracker = new Events((key, detail) -> {
		if (events.size() < 64) events.add(event(key, detail));
	});
	private float turnYaw, turnPitch, lastYaw = Float.NaN, lastPitch;
	private boolean toggle;
	private boolean wasInWorld;

	// from Local AI (written by the HTTP thread)
	private volatile boolean inFlight;
	private volatile long retryAt;
	private volatile long lastAnswer;
	private volatile String control = "off";
	private volatile Collection<String> want = List.of();
	private volatile Input input = Input.NONE;
	private volatile String botName = "AI";
	private volatile String overlay = "";
	private volatile String say = "";
	private volatile String trouble = "";
	private volatile boolean toldTrouble;

	private volatile BotDriver bot;

	boolean linked() {
		return System.currentTimeMillis() - lastAnswer < 3000;
	}

	String control() {
		return control;
	}

	/** J: Local AI starts or stops the AI with the mode picked there. */
	void toggle(Minecraft mc) {
		if (!linked()) {
			AiControlClient.say(mc, trouble.isBlank() ? "Local AI isn't running. Open Local AI (Minecraft AI) first." : trouble);
			return;
		}
		toggle = true;
	}

	BotDriver bot() {
		return bot;
	}

	/** Every client tick. */
	void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		boolean inWorld = p != null && mc.level != null;
		String now = control;
		boolean menu = Compat.screen(mc) != null;

		if (inWorld) {
			ticks++;
			if (!"bot".equals(now)) tracker.tick(p);
			trackHuman(p);
			if ("take_over".equals(now) && !menu) takeOver.apply(mc, p, input);
			else takeOver.release(mc);
			if (!"off".equals(now) && !"bot".equals(now)) {
				senses.start(mc);
				senses.tick(mc, want);
			} else {
				senses.stop(mc);
			}
		} else {
			takeOver.release(mc);
			senses.stop(mc);
			lastYaw = Float.NaN;
		}
		driveBot(mc, inWorld ? now : "off");
		showAndSay(mc);

		if (!inFlight && System.currentTimeMillis() >= retryAt && (inWorld || wasInWorld)) send(mc, inWorld, menu);
		wasInWorld = inWorld;
	}

	private void trackHuman(LocalPlayer p) {
		if (!Float.isNaN(lastYaw)) {
			turnYaw += Mth.wrapDegrees(p.getYRot() - lastYaw);
			turnPitch += p.getXRot() - lastPitch;
		}
		lastYaw = p.getYRot();
		lastPitch = p.getXRot();
	}

	private JsonObject human(Minecraft mc, LocalPlayer p) {
		Options o = mc.options;
		JsonArray keys = new JsonArray();
		if (o.keyUp.isDown()) keys.add("forward");
		if (o.keyDown.isDown()) keys.add("back");
		if (o.keyLeft.isDown()) keys.add("left");
		if (o.keyRight.isDown()) keys.add("right");
		if (o.keyJump.isDown()) keys.add("jump");
		if (p.isShiftKeyDown()) keys.add("sneak");
		if (p.isSprinting()) keys.add("sprint");
		if (o.keyAttack.isDown()) keys.add("attack");
		if (o.keyUse.isDown()) keys.add("use");
		JsonObject h = new JsonObject();
		h.add("keys", keys);
		JsonArray turn = new JsonArray();
		turn.add(Math.round(turnYaw * 100) / 100.0);
		turn.add(Math.round(turnPitch * 100) / 100.0);
		h.add("turn", turn);
		h.addProperty("hotbar", p.getInventory().getSelectedSlot());
		turnYaw = turnPitch = 0;
		return h;
	}

	private void send(Minecraft mc, boolean inWorld, boolean menu) {
		JsonObject body = new JsonObject();
		body.addProperty("link", id);
		body.addProperty("mc", mcVersion);
		body.addProperty("world", inWorld);
		IntegratedServer server = mc.getSingleplayerServer();
		body.addProperty("can_bot", server != null);
		body.addProperty("ticks", Math.max(1, ticks));
		body.addProperty("screen_open", menu);
		if (toggle) body.addProperty("hotkey", "toggle");
		toggle = false;
		ticks = 0;
		String now = control;
		if (inWorld) {
			LocalPlayer p = mc.player;
			body.add("human", human(mc, p));
			JsonArray ev = new JsonArray();
			BotDriver b = bot;
			if ("bot".equals(now) && b != null) {
				for (Map.Entry<String, String> e; (e = b.events.poll()) != null; ) ev.add(event(e.getKey(), e.getValue()));
			} else {
				events.forEach(ev::add);
			}
			events.clear();
			body.add("events", ev);
			body.add("chat", "off".equals(now) ? new JsonArray() : ChatFeed.take());
			Collection<String> w = want;
			if (!w.isEmpty()) {
				JsonObject state = null;
				if ("bot".equals(now)) {
					if (b != null) state = b.state;
				} else {
					state = Observer.observe(p, w);
					for (var en : senses.extras(w).entrySet()) state.add(en.getKey(), en.getValue());
				}
				if (state != null) body.add("state", state);
			}
		} else {
			ChatFeed.take();
		}
		inFlight = true;
		bridge.post("/v2/link", body, Duration.ofSeconds(4)).whenComplete((r, err) -> {
			inFlight = false;
			if (err != null || r == null) {
				lost(err);
				return;
			}
			answer(r);
		});
	}

	private void answer(JsonObject r) {
		lastAnswer = System.currentTimeMillis();
		trouble = "";
		toldTrouble = false;
		control = text(r, "control", "off");
		List<String> w = new ArrayList<>();
		if (r.has("want") && r.get("want").isJsonArray()) {
			for (JsonElement e : r.getAsJsonArray("want")) w.add(e.getAsString());
		}
		want = w;
		input = r.has("input") && r.get("input").isJsonObject() ? Input.parse(r.getAsJsonObject("input")) : Input.NONE;
		botName = text(r, "bot_name", "AI");
		String o = text(r, "overlay", "");
		if (!o.isBlank()) overlay = o;
		String s = text(r, "say", "");
		if (!s.isBlank()) say = s;
	}

	private void lost(Throwable err) {
		boolean wasOn = !"off".equals(control);
		control = "off";
		want = List.of();
		input = Input.NONE;
		retryAt = System.currentTimeMillis() + RETRY_MS;
		String why = Bridge.message(err);
		if (why.contains("unknown path")) why = "This Local AI is too old for AI Control: update Local AI (MCOS Store).";
		trouble = why;
		if (wasOn) overlay = "AI stopped: " + why;
		bridge.status(); // finds Local AI again if it moved to another port
	}

	private void driveBot(Minecraft mc, String now) {
		IntegratedServer server = mc.getSingleplayerServer();
		BotDriver b = bot;
		if ("bot".equals(now) && server != null && mc.player != null) {
			if (b == null) {
				BotDriver d = new BotDriver(server, mc.player.getUUID(), botName);
				bot = d;
				server.execute(() -> AiControlClient.setBot(d));
				b = d;
			}
			b.input = input;
			b.want = want;
		} else if (b != null) {
			bot = null;
			BotDriver gone = b;
			if (server != null) {
				server.execute(() -> {
					gone.remove();
					AiControlClient.clearBot(gone);
				});
			}
		}
	}

	private void showAndSay(Minecraft mc) {
		String o = overlay;
		if (!o.isBlank()) {
			overlay = "";
			AiControlClient.say(mc, o);
		}
		String line = say;
		if (line.isBlank()) return;
		say = "";
		line = cleanChat(line);
		if (line.isEmpty()) return;
		String now = control;
		BotDriver b = bot;
		IntegratedServer server = mc.getSingleplayerServer();
		if ("take_over".equals(now) && mc.player != null) {
			mc.player.connection.sendChat(line);
		} else if ("bot".equals(now) && b != null && server != null) {
			String l = line;
			server.execute(() -> b.chat(l));
		}
	}

	/** Called when the game shuts a world: lets go of everything. */
	void release(Minecraft mc) {
		takeOver.release(mc);
		senses.stop(mc);
	}

	/** A chat line the AI may send: plain text, never a command, at most 200 characters. */
	static String cleanChat(String s) {
		s = s.replaceAll("[\\p{Cntrl}\u00a7]", " ").replaceAll("\\s+", " ").trim();
		while (s.startsWith("/")) s = s.substring(1).trim();
		return s.length() > 200 ? s.substring(0, 200) : s;
	}

	private static JsonObject event(String key, String detail) {
		JsonObject e = new JsonObject();
		e.addProperty("event", key);
		if (!detail.isBlank()) e.addProperty("detail", detail);
		return e;
	}

	private static String text(JsonObject o, String key, String def) {
		return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : def;
	}

	/** Your own player's actions that the game reports as events (hit, place, break). */
	Events tracker() {
		return tracker;
	}
}
