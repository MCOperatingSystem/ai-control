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

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.kinggregv.aicontrol.graph.NodeType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Notices game events for one player and turns them into reward events. Things the player does
 * (hit, break, place) are reported by whoever controls the player; the rest is noticed by comparing
 * the player from one tick to the next, so it works the same for your own player and for the bot.
 */
public final class RewardTracker {
	public interface Sink {
		void reward(NodeType event, String detail);
	}

	private final Sink sink;
	private boolean started;
	private boolean dead;
	private float health;
	private int food;
	private int xp;
	private int items;
	private long aliveTicks;
	private int stillTicks;
	private Vec3 stillFrom;
	private final Set<Long> chunks = new HashSet<>();
	/** Mobs this player hit, and the tick it last hit them: a death soon after is a kill. */
	private final Map<Entity, Long> hit = new LinkedHashMap<>();
	private final Map<BlockPos, Long> placing = new LinkedHashMap<>();
	private long tick;

	public RewardTracker(Sink sink) {
		this.sink = sink;
	}

	public void onAttack(Entity target) {
		if (!(target instanceof LivingEntity) || !target.isAlive()) return;
		hit.put(target, tick);
		sink.reward(NodeType.EV_HIT, Observer.id(target));
	}

	public void onBreak(String blockId) {
		sink.reward(NodeType.EV_BREAK, blockId);
	}

	/** A right click on a block with something in hand: a block may get placed at {@code where}. */
	public void onUseOnBlock(Player p, BlockPos where) {
		if (p.level().getBlockState(where).canBeReplaced()) placing.put(where.immutable(), tick);
	}

	public void tick(Player p) {
		tick++;
		if (!started) {
			reset(p);
			started = true;
			chunks.add(chunk(p));
			return;
		}
		if (p.isDeadOrDying() || p.getHealth() <= 0) {
			if (!dead) {
				dead = true;
				sink.reward(NodeType.EV_DIE, "");
			}
			return;
		}
		if (dead || p.isRemoved()) {
			// respawned (or the bot came back): start counting from here
			dead = false;
			reset(p);
			return;
		}

		float h = p.getHealth();
		if (h < health - 0.01f) sink.reward(NodeType.EV_DAMAGE, Observer.round(health - h) + " health");
		else if (h > health + 0.01f) sink.reward(NodeType.EV_HEAL, "");
		health = h;

		int f = p.getFoodData().getFoodLevel();
		if (f > food) sink.reward(NodeType.EV_EAT, "");
		food = f;

		if (p.totalExperience > xp) sink.reward(NodeType.EV_XP, (p.totalExperience - xp) + " xp");
		xp = p.totalExperience;

		int n = Observer.itemCount(p);
		if (n > items) sink.reward(NodeType.EV_PICKUP, (n - items) + " items");
		items = n;

		if (chunks.add(chunk(p))) sink.reward(NodeType.EV_EXPLORE, "");

		if (++aliveTicks % 1200 == 0) sink.reward(NodeType.EV_SURVIVE, (aliveTicks / 1200) + " min");

		if (stillFrom == null || p.position().distanceToSqr(stillFrom) > 1.0) {
			stillFrom = p.position();
			stillTicks = 0;
		} else if (++stillTicks >= 200) {
			stillTicks = 0;
			sink.reward(NodeType.EV_IDLE, "");
		}

		for (Iterator<Map.Entry<Entity, Long>> it = hit.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			Entity target = e.getKey();
			boolean dying = target instanceof LivingEntity le && (le.isDeadOrDying() || le.deathTime > 0);
			if (dying) {
				sink.reward(NodeType.EV_KILL, Observer.id(target));
				it.remove();
			} else if (target.isRemoved() || tick - e.getValue() > 200) {
				it.remove();
			}
		}

		for (Iterator<Map.Entry<BlockPos, Long>> it = placing.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			var state = p.level().getBlockState(e.getKey());
			if (!state.canBeReplaced()) {
				sink.reward(NodeType.EV_PLACE, Observer.id(state));
				it.remove();
			} else if (tick - e.getValue() > 10) {
				it.remove();
			}
		}
	}

	private static long chunk(Player p) {
		return ((long) (p.getBlockX() >> 4) << 32) | ((p.getBlockZ() >> 4) & 0xffffffffL);
	}

	private void reset(Player p) {
		health = p.getHealth();
		food = p.getFoodData().getFoodLevel();
		xp = p.totalExperience;
		items = Observer.itemCount(p);
		aliveTicks = 0;
		stillTicks = 0;
		stillFrom = p.position();
		hit.clear();
		placing.clear();
	}
}
