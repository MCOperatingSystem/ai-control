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

import net.kinggregv.aicontrol.client.mixin.KeyMappingAccessor;
import net.kinggregv.aicontrol.game.Actions;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/** "Take over my player": presses your keys and moves your mouse for the AI. */
final class TakeOver {
	private boolean pressed;

	void apply(Minecraft mc, LocalPlayer p, Actions.Controls c) {
		Options o = mc.options;
		pressed = true;
		hold(o.keyUp, c.forward > 0.3f, false);
		hold(o.keyDown, c.forward < -0.3f, false);
		hold(o.keyLeft, c.strafe < -0.3f, false);
		hold(o.keyRight, c.strafe > 0.3f, false);
		hold(o.keyJump, c.jump, false);
		hold(o.keyShift, c.sneak, o.toggleCrouch().get());
		hold(o.keySprint, c.sprint, o.toggleSprint().get());
		hold(o.keyAttack, c.attackHold, false);
		hold(o.keyUse, c.useHold, false);
		if (c.attackClick) click(o.keyAttack);
		if (c.useClick) click(o.keyUse);
		if (c.hotbar >= 0 && c.hotbar < 9) click(o.keyHotbarSlots[c.hotbar]);

		float yaw = p.getYRot(), pitch = p.getXRot();
		if (c.snapPitchOnly) {
			pitch = c.snapPitch;
		} else if (!Float.isNaN(c.snapYaw)) {
			// shortest turn to the asked angle, so the view doesn't spin round
			yaw += Mth.wrapDegrees(c.snapYaw - yaw);
			pitch = c.snapPitch;
		}
		if (yaw != p.getYRot() || pitch != p.getXRot() || c.turnYaw != 0 || c.turnPitch != 0) {
			yaw += c.turnYaw;
			pitch = Math.clamp(pitch + c.turnPitch, -90f, 90f);
			p.setYRot(yaw);
			p.setXRot(pitch);
			p.setYHeadRot(yaw);
		}
	}

	/** Lets go of every key the AI held. */
	void release(Minecraft mc) {
		if (!pressed) return;
		pressed = false;
		Options o = mc.options;
		for (KeyMapping k : new KeyMapping[] {o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyAttack, o.keyUse}) k.setDown(false);
		hold(o.keyShift, false, o.toggleCrouch().get());
		hold(o.keySprint, false, o.toggleSprint().get());
	}

	/** Holds or releases a key. Toggle keys (toggle sneak/sprint) flip on each press. */
	private static void hold(KeyMapping k, boolean down, boolean toggle) {
		if (k.isDown() == down) return;
		k.setDown(toggle || down);
	}

	private static void click(KeyMapping k) {
		KeyMappingAccessor a = (KeyMappingAccessor) k;
		a.aicontrol$setClickCount(a.aicontrol$getClickCount() + 1);
	}
}
