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
import net.kinggregv.aicontrol.game.Actions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/** "Watch me and learn": writes down what you do as the same actions the AI can use. */
final class Watcher {
	private JsonArray out = new JsonArray();
	private float fwd, str;
	private int moveTicks;
	private float yaw, pitch;
	private boolean jump, sneak, sprint, attack, use;
	private int attackTicks, useTicks;
	private int slot = -1;
	private float lastYaw = Float.NaN, lastPitch;

	void tick(Minecraft mc, LocalPlayer p) {
		Options o = mc.options;
		float f = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0);
		float s = (o.keyRight.isDown() ? 1 : 0) - (o.keyLeft.isDown() ? 1 : 0);
		if (f != fwd || s != str) {
			flushMove();
			fwd = f;
			str = s;
		}
		moveTicks++;

		if (!Float.isNaN(lastYaw)) {
			yaw += Mth.wrapDegrees(p.getYRot() - lastYaw);
			pitch += p.getXRot() - lastPitch;
		}
		lastYaw = p.getYRot();
		lastPitch = p.getXRot();

		boolean j = o.keyJump.isDown();
		if (j && !jump) {
			flushLook();
			out.add(Actions.action("jump"));
		}
		jump = j;
		boolean sn = p.isShiftKeyDown();
		if (sn != sneak) out.add(Actions.action(sn ? "sneak_on" : "sneak_off"));
		sneak = sn;
		boolean sp = p.isSprinting();
		if (sp != sprint) out.add(Actions.action(sp ? "sprint_on" : "sprint_off"));
		sprint = sp;

		boolean a = o.keyAttack.isDown();
		if (a) attackTicks++;
		if (!a && attack) {
			flushLook();
			out.add(Actions.action(attackTicks <= 3 ? "attack" : "mine"));
			attackTicks = 0;
		}
		attack = a;
		boolean u = o.keyUse.isDown();
		if (u) useTicks++;
		if (!u && use) {
			flushLook();
			out.add(Actions.action(useTicks <= 3 ? "use" : "use_hold"));
			useTicks = 0;
		}
		use = u;

		int sel = p.getInventory().getSelectedSlot();
		if (slot >= 0 && sel != slot) out.add(Actions.action("hotbar_" + (sel + 1)));
		slot = sel;
	}

	/** Mouse turns, as the same 15 degree steps the AI uses. */
	private void flushLook() {
		repeat(yaw > 0 ? "look_right" : "look_left", Math.round(Math.abs(yaw) / Actions.TURN_DEGREES), 12);
		repeat(pitch > 0 ? "look_down" : "look_up", Math.round(Math.abs(pitch) / Actions.TURN_DEGREES), 6);
		yaw = pitch = 0;
	}

	/** Walking, as the same half-second steps the AI uses. */
	private void flushMove() {
		flushLook();
		if (moveTicks > 0) {
			int steps = Math.max(1, Math.round(moveTicks / (float) Actions.MOVE_TICKS));
			String name = fwd > 0 ? "move_forward" : fwd < 0 ? "move_back" : str < 0 ? "strafe_left" : str > 0 ? "strafe_right" : "stop";
			repeat(name, steps, 6);
		}
		moveTicks = 0;
	}

	private void repeat(String name, int times, int max) {
		for (int i = 0; i < Math.min(times, max); i++) out.add(Actions.action(name));
	}

	/** What you did since the last call. */
	JsonArray take() {
		flushMove();
		JsonArray r = out;
		out = new JsonArray();
		return r;
	}
}
