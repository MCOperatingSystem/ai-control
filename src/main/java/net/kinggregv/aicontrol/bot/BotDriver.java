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
package net.kinggregv.aicontrol.bot;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.kinggregv.aicontrol.game.Events;
import net.kinggregv.aicontrol.game.Input;
import net.kinggregv.aicontrol.game.Observer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
//? if >=26.3 {
import net.minecraft.world.item.component.SwingAnimation;
//?}

/**
 * Spawns the bot next to you and moves it with the keys and mouse Local AI sends, on the server thread;
 * respawns it after death. What happens to it (events) and what it sees go back through the link.
 */
public final class BotDriver {
	private final MinecraftServer server;
	private final UUID owner;
	private final String name;
	private BotPlayer bot;
	private int deadTicks;
	private BlockPos mining;
	private float mineProgress;
	private int useTicks;

	/** Events for the link (read on the client thread). */
	public final ConcurrentLinkedQueue<Map.Entry<String, String>> events = new ConcurrentLinkedQueue<>();
	private final Events tracker = new Events((key, detail) -> {
		if (events.size() < 64) events.add(Map.entry(key, detail));
	});
	/** Set by the link: the keys and mouse to use, and what Local AI wants to see. */
	public volatile Input input = Input.NONE;
	public volatile Collection<String> want = List.of();
	/** What the bot sees, for the link (null until asked). */
	public volatile JsonObject state;

	public BotDriver(MinecraftServer server, UUID owner, String name) {
		this.server = server;
		this.owner = owner;
		this.name = name.isBlank() ? "AI" : name.length() > 16 ? name.substring(0, 16) : name;
	}

	public String name() {
		return name;
	}

	/** Runs on the server thread, every server tick. */
	public void tick() {
		if (bot == null) {
			spawn();
			if (bot == null) return;
		}
		if (bot.isDeadOrDying()) {
			tracker.tick(bot); // sees the death
			if (++deadTicks > 40) {
				remove();
				deadTicks = 0;
			}
			return;
		}
		tracker.tick(bot);
		apply(input);
		bot.doTick();
		((ServerLevel) bot.level()).getChunkSource().move(bot);
		Collection<String> w = want;
		if (!w.isEmpty()) state = Observer.observe(bot, w);
	}

	private void spawn() {
		ServerPlayer you = server.getPlayerList().getPlayer(owner);
		if (you == null) return;
		ServerLevel level = (ServerLevel) you.level();
		// a free name: "AI", or "AI2", "AI3"... if someone with that name is already in
		String free = name;
		for (int i = 2; server.getPlayerList().getPlayerByName(free) != null && i < 100; i++) {
			free = (name.length() > 14 ? name.substring(0, 14) : name) + i;
		}
		UUID id = UUID.nameUUIDFromBytes(("OfflinePlayer:" + free).getBytes(StandardCharsets.UTF_8));
		bot = new BotPlayer(level, new GameProfile(id, free));
		bot.setGameMode(GameType.SURVIVAL);
		var look = you.getLookAngle();
		bot.snapTo(you.getX() + look.x * 2, you.getY(), you.getZ() + look.z * 2, you.getYRot() + 180, 0);
		server.getPlayerList().broadcastAll(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(bot)));
		level.addNewPlayer(bot);
	}

	/** Says a line in chat as the bot (server thread). */
	public void chat(String line) {
		if (bot == null) return;
		server.getPlayerList().broadcastSystemMessage(Component.literal("<" + bot.getName().getString() + "> " + line), false);
	}

	public void remove() {
		if (bot == null) return;
		ServerLevel level = (ServerLevel) bot.level();
		level.removePlayerImmediately(bot, Entity.RemovalReason.DISCARDED);
		server.getPlayerList().broadcastAll(new ClientboundPlayerInfoRemovePacket(List.of(bot.getUUID())));
		if (mining != null) level.destroyBlockProgress(bot.getId(), mining, -1);
		bot = null;
		mining = null;
	}

	private void apply(Input c) {
		boolean once = c.takeOnce();
		boolean sneak = c.held("sneak");
		bot.setShiftKeyDown(sneak);
		float speed = sneak ? 0.3f : 1f;
		float forward = (c.held("forward") ? 1 : 0) - (c.held("back") ? 1 : 0);
		float strafe = (c.held("right") ? 1 : 0) - (c.held("left") ? 1 : 0);
		bot.zza = forward * speed;
		bot.xxa = -strafe * speed;
		bot.setSprinting(c.held("sprint") && forward > 0 && !sneak);
		bot.setJumping(c.held("jump"));

		if (once) {
			float yaw = bot.getYRot(), pitch = bot.getXRot();
			if (!Float.isNaN(c.snapPitch)) {
				if (!Float.isNaN(c.snapYaw)) yaw = c.snapYaw;
				pitch = c.snapPitch;
			}
			yaw += c.turnYaw;
			pitch = Math.clamp(pitch + c.turnPitch, -90f, 90f);
			bot.setYRot(yaw);
			bot.setXRot(pitch);
			bot.setYHeadRot(yaw);
			bot.setYBodyRot(yaw);
			if (c.hotbar >= 0) bot.getInventory().setSelectedSlot(c.hotbar);
		}

		boolean attackClick = once && c.attackClick;
		if (attackClick || c.held("attack")) attack(attackClick);
		else stopMining();

		if (once && c.useClick) use();
		else if (c.held("use")) {
			if (useTicks++ == 0) use();
		} else if (useTicks > 0) {
			useTicks = 0;
			if (bot.isUsingItem()) bot.releaseUsingItem();
		}
	}

	private void swing() {
		//? if >=26.3 {
		bot.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		//?} else {
		/*bot.swing(InteractionHand.MAIN_HAND);
		*///?}
	}

	private void attack(boolean click) {
		HitResult hit = Observer.crosshair(bot);
		if (hit instanceof EntityHitResult eh) {
			stopMining();
			// a held button attacks again once the weapon has recharged, like holding the mouse
			if (click || bot.getAttackStrengthScale(0.5f) >= 1f) {
				tracker.onAttack(eh.getEntity());
				bot.attack(eh.getEntity());
				bot.resetAttackStrengthTicker();
				swing();
			}
			return;
		}
		if (!(hit instanceof BlockHitResult bh) || hit.getType() != HitResult.Type.BLOCK) {
			stopMining();
			if (click) swing();
			return;
		}
		BlockPos pos = bh.getBlockPos();
		ServerLevel level = (ServerLevel) bot.level();
		BlockState state = level.getBlockState(pos);
		if (!pos.equals(mining)) {
			stopMining();
			mining = pos;
			mineProgress = 0;
		}
		mineProgress += state.getDestroyProgress(bot, level, pos);
		swing();
		if (mineProgress >= 1f) {
			String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
			if (bot.gameMode.destroyBlock(pos)) tracker.onBreak(id);
			level.destroyBlockProgress(bot.getId(), pos, -1);
			mining = null;
			mineProgress = 0;
		} else {
			level.destroyBlockProgress(bot.getId(), pos, (int) (mineProgress * 10f));
		}
	}

	private void stopMining() {
		if (mining != null) {
			((ServerLevel) bot.level()).destroyBlockProgress(bot.getId(), mining, -1);
			mining = null;
			mineProgress = 0;
		}
	}

	private void use() {
		ServerLevel level = (ServerLevel) bot.level();
		HitResult hit = Observer.crosshair(bot);
		InteractionHand hand = InteractionHand.MAIN_HAND;
		if (hit instanceof EntityHitResult eh) {
			//? if >=26.1 {
			InteractionResult r = bot.interactOn(eh.getEntity(), hand, eh.getLocation());
			//?} else {
			/*InteractionResult r = bot.interactOn(eh.getEntity(), hand);
			*///?}
			if (r.consumesAction()) {
				swing();
				return;
			}
		} else if (hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK) {
			BlockPos where = bh.getBlockPos().relative(bh.getDirection());
			tracker.onUseOnBlock(bot, level.getBlockState(bh.getBlockPos()).canBeReplaced() ? bh.getBlockPos() : where);
			InteractionResult r = bot.gameMode.useItemOn(bot, level, bot.getItemInHand(hand), hand, bh);
			if (r.consumesAction()) {
				swing();
				return;
			}
		}
		if (bot.gameMode.useItem(bot, level, bot.getItemInHand(hand), hand).consumesAction()) swing();
	}
}
