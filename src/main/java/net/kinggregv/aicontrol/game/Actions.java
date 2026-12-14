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

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Set;
import net.kinggregv.aicontrol.graph.NodeType;

/**
 * The actions the AI may use (one per output node wired to it), and the runner that turns the
 * AI's list of actions into keyboard and mouse state tick by tick.
 */
public final class Actions {
	/** What the player's keys and mouse do this tick. */
	public static final class Controls {
		public float forward, strafe;
		public boolean jump, sneak, sprint;
		public boolean attackClick, attackHold, useClick, useHold;
		public int hotbar = -1;
		public float turnYaw, turnPitch;
		public float snapYaw = Float.NaN, snapPitch = Float.NaN;
	}

	private Actions() {}

	/** Declarations for /v1/session: name, description and a JSON schema of the arguments. */
	public static JsonArray declare(Set<NodeType> outputs) {
		JsonArray a = new JsonArray();
		for (NodeType t : outputs) {
			switch (t) {
				case OUT_WALK -> a.add(decl("move", "Walk with W A S D. forward 1 = W, -1 = S; strafe 1 = D (right), -1 = A (left); for some ticks (20 ticks = 1 second).",
					num("forward", -1, 1), num("strafe", -1, 1), num("ticks", 1, 60)));
				case OUT_JUMP -> a.add(decl("jump", "Jump once (space)."));
				case OUT_SNEAK -> a.add(decl("sneak", "Turn sneaking (shift) on or off. Sneaking stops you falling off edges.", bool("on")));
				case OUT_SPRINT -> a.add(decl("sprint", "Turn sprinting on or off. Only works while walking forward.", bool("on")));
				case OUT_LOOK -> a.add(decl("look", "Move the mouse: turn by yaw degrees (positive = right) and pitch degrees (positive = down).",
					num("yaw", -180, 180), num("pitch", -90, 90)));
				case OUT_SNAP -> a.add(decl("snap_view", "Turn instantly to an exact angle. yaw: 0 = south, 90 = west, 180 = north, -90 = east. pitch: -90 = straight up, 0 = level, 90 = straight down.",
					num("yaw", -180, 180), num("pitch", -90, 90)));
				case OUT_ATTACK -> a.add(decl("attack", "Left click: hit what you look at. hold_ticks > 0 keeps the button down, which mines the block you look at.",
					num("hold_ticks", 0, 200)));
				case OUT_USE -> a.add(decl("use", "Right click: place the held block, use or eat the held item, open doors. hold_ticks > 0 keeps the button down (eating, drawing a bow).",
					num("hold_ticks", 0, 200)));
				case OUT_HOTBAR -> a.add(decl("hotbar", "Pick hotbar slot 1 to 9.", num("slot", 1, 9)));
				default -> { }
			}
		}
		a.add(decl("wait", "Do nothing for some ticks.", num("ticks", 1, 100)));
		return a;
	}

	private static JsonObject decl(String name, String description, JsonObject... params) {
		JsonObject d = new JsonObject();
		d.addProperty("name", name);
		d.addProperty("description", description);
		JsonObject schema = new JsonObject();
		schema.addProperty("type", "object");
		JsonObject props = new JsonObject();
		for (JsonObject p : params) props.add(p.remove("_name").getAsString(), p);
		schema.add("properties", props);
		d.add("params", schema);
		return d;
	}

	private static JsonObject num(String name, double min, double max) {
		JsonObject p = new JsonObject();
		p.addProperty("_name", name);
		p.addProperty("type", "number");
		p.addProperty("minimum", min);
		p.addProperty("maximum", max);
		return p;
	}

	private static JsonObject bool(String name) {
		JsonObject p = new JsonObject();
		p.addProperty("_name", name);
		p.addProperty("type", "boolean");
		return p;
	}

	/** One action from the AI, already checked against what it may do. */
	record Step(String name, float a, float b, int ticks) {}

	/** Turns the AI's actions into controls, one tick at a time. */
	public static final class Runner {
		private final Deque<Step> queue = new ArrayDeque<>();
		private Step current;
		private int left;
		private boolean sneak, sprint;
		private float yawLeft, pitchLeft;
		private int jumpTicks;

		public synchronized void replace(JsonArray actions, Set<NodeType> allowed) {
			queue.clear();
			current = null;
			left = 0;
			for (JsonElement e : actions) {
				if (!e.isJsonObject()) continue;
				JsonObject o = e.getAsJsonObject();
				if (!o.has("name")) continue;
				JsonObject args = o.has("args") && o.get("args").isJsonObject() ? o.getAsJsonObject("args") : new JsonObject();
				Step s = parse(o.get("name").getAsString(), args, allowed);
				if (s != null) queue.add(s);
			}
		}

		public synchronized boolean idle() {
			return current == null && queue.isEmpty();
		}

		public synchronized void clear() {
			queue.clear();
			current = null;
			sneak = sprint = false;
			yawLeft = pitchLeft = 0;
			jumpTicks = 0;
		}

		private static Step parse(String name, JsonObject args, Set<NodeType> allowed) {
			return switch (name) {
				case "move" -> allowed.contains(NodeType.OUT_WALK)
					? new Step(name, clamp(f(args, "forward", 0), -1, 1), clamp(f(args, "strafe", 0), -1, 1), (int) clamp(f(args, "ticks", 10), 1, 60)) : null;
				case "jump" -> allowed.contains(NodeType.OUT_JUMP) ? new Step(name, 0, 0, 0) : null;
				case "sneak" -> allowed.contains(NodeType.OUT_SNEAK) ? new Step(name, b(args, "on") ? 1 : 0, 0, 0) : null;
				case "sprint" -> allowed.contains(NodeType.OUT_SPRINT) ? new Step(name, b(args, "on") ? 1 : 0, 0, 0) : null;
				case "look" -> allowed.contains(NodeType.OUT_LOOK)
					? new Step(name, clamp(f(args, "yaw", 0), -180, 180), clamp(f(args, "pitch", 0), -90, 90), 0) : null;
				case "snap_view" -> allowed.contains(NodeType.OUT_SNAP)
					? new Step(name, clamp(f(args, "yaw", 0), -180, 180), clamp(f(args, "pitch", 0), -90, 90), 0) : null;
				case "attack" -> allowed.contains(NodeType.OUT_ATTACK) ? new Step(name, 0, 0, (int) clamp(f(args, "hold_ticks", 0), 0, 200)) : null;
				case "use" -> allowed.contains(NodeType.OUT_USE) ? new Step(name, 0, 0, (int) clamp(f(args, "hold_ticks", 0), 0, 200)) : null;
				case "hotbar" -> allowed.contains(NodeType.OUT_HOTBAR) ? new Step(name, clamp(f(args, "slot", 1), 1, 9), 0, 0) : null;
				case "wait" -> new Step(name, 0, 0, (int) clamp(f(args, "ticks", 20), 1, 100));
				default -> null;
			};
		}

		/** The controls for this tick. Instant actions run straight away; move, wait and holds take their ticks. */
		public synchronized Controls tick() {
			Controls c = new Controls();
			int guard = 0;
			while (current == null && !queue.isEmpty() && guard++ < 32) {
				Step s = queue.poll();
				switch (s.name()) {
					case "jump" -> jumpTicks = 3;
					case "sneak" -> sneak = s.a() > 0;
					case "sprint" -> sprint = s.a() > 0;
					case "look" -> {
						yawLeft += s.a();
						pitchLeft += s.b();
					}
					case "snap_view" -> {
						c.snapYaw = s.a();
						c.snapPitch = s.b();
						yawLeft = pitchLeft = 0;
					}
					case "hotbar" -> c.hotbar = (int) s.a() - 1;
					case "attack" -> {
						if (s.ticks() == 0) c.attackClick = true;
						else start(s);
					}
					case "use" -> {
						if (s.ticks() == 0) c.useClick = true;
						else start(s);
					}
					default -> start(s); // move, wait
				}
			}
			if (current != null) {
				switch (current.name()) {
					case "move" -> {
						c.forward = current.a();
						c.strafe = current.b();
					}
					case "attack" -> c.attackHold = true;
					case "use" -> c.useHold = true;
					default -> { }
				}
				if (--left <= 0) current = null;
			}
			// turning is spread over a few ticks, like a real mouse
			if (yawLeft != 0 || pitchLeft != 0) {
				float y = Math.abs(yawLeft) <= 20 ? yawLeft : Math.copySign(20, yawLeft);
				float p = Math.abs(pitchLeft) <= 20 ? pitchLeft : Math.copySign(20, pitchLeft);
				c.turnYaw = y;
				c.turnPitch = p;
				yawLeft -= y;
				pitchLeft -= p;
			}
			if (jumpTicks > 0) {
				c.jump = true;
				jumpTicks--;
			}
			c.sneak = sneak;
			c.sprint = sprint;
			return c;
		}

		private void start(Step s) {
			current = s;
			left = Math.max(1, s.ticks());
		}
	}

	private static float f(JsonObject o, String k, float def) {
		try {
			return o.has(k) ? o.get(k).getAsFloat() : def;
		} catch (RuntimeException e) {
			return def;
		}
	}

	private static boolean b(JsonObject o, String k) {
		try {
			return !o.has(k) || o.get(k).getAsBoolean();
		} catch (RuntimeException e) {
			return true;
		}
	}

	private static float clamp(float v, float lo, float hi) {
		return Float.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
	}

	/** One action as sent to the AI, for watch mode. */
	public static JsonObject action(String name, Object... kv) {
		JsonObject o = new JsonObject();
		o.addProperty("name", name);
		JsonObject args = new JsonObject();
		for (int i = 0; i + 1 < kv.length; i += 2) {
			Object v = kv[i + 1];
			if (v instanceof Boolean bv) args.addProperty((String) kv[i], bv);
			else args.addProperty((String) kv[i], (Number) v);
		}
		o.add("args", args);
		return o;
	}
}
