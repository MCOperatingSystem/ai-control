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
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Builds what the game shows about a player (your own player, or the bot), only the parts Local AI asks for. */
public final class Observer {
	public static final double REACH = 4.5;
	private static final int ENTITY_RANGE = 24;
	private static final int BLOCK_RANGE = 8;
	/** Blocks too common to be worth listing as "notable". */
	private static final Set<String> COMMON = Set.of("air", "cave_air", "void_air", "stone", "dirt", "grass_block", "deepslate",
		"tuff", "andesite", "diorite", "granite", "netherrack", "sand", "sandstone", "gravel", "short_grass", "tall_grass",
		"bedrock", "end_stone", "calcite", "podzol", "coarse_dirt", "snow", "fern", "large_fern", "red_sand", "terracotta",
		"blackstone", "basalt", "soul_sand", "soul_soil", "moss_block", "mud", "clay", "dripstone_block", "cobblestone");

	private Observer() {}

	/** What the game shows, only the parts Local AI asked for (player, looking_at, entities, blocks, inventory, features). */
	public static JsonObject observe(Player p, Collection<String> want) {
		JsonObject o = new JsonObject();
		if (want.contains("player")) o.add("player", player(p));
		if (want.contains("looking_at")) o.add("looking_at", lookingAt(p));
		if (want.contains("entities")) o.add("entities", entities(p));
		if (want.contains("blocks")) o.add("blocks", blocks(p));
		if (want.contains("inventory")) o.add("inventory", inventory(p));
		if (!want.contains("features")) return o;
		o.addProperty("features_version", FEATURES_VERSION);
		JsonArray f = new JsonArray();
		for (float v : features(p)) f.add(Math.round(v * 1000) / 1000.0);
		o.add("features", f);
		return o;
	}

	public static final int FEATURES_VERSION = 1;
	/** What each number in "features" is, in order (also in the README). */
	public static final String[] FEATURE_NAMES = {
		"health", "food", "armor", "air", "on_ground", "in_water", "in_lava", "on_fire",
		"yaw_sin", "yaw_cos", "pitch", "vel_x", "vel_y", "vel_z", "daytime", "selected_slot", "holding_item", "holding_block",
		"target_none", "target_block", "target_entity", "target_distance", "target_hostile",
		"hostile_present", "hostile_dx", "hostile_dy", "hostile_dz", "hostile_distance",
		"passive_present", "passive_dx", "passive_dy", "passive_dz", "passive_distance",
		"solid_below", "solid_feet", "solid_head", "solid_front_feet", "solid_front_head", "solid_front_below",
		"solid_left", "solid_right", "solid_behind", "liquid_front_below", "light_level",
	};

	/**
	 * A fixed-length list of numbers, each roughly between -1 and 1, for models that start empty and learn only from
	 * points: they can't read the JSON above. Positions are relative to where the player looks (x right, z ahead).
	 */
	public static float[] features(Player p) {
		float[] f = new float[FEATURE_NAMES.length];
		int i = 0;
		Level level = p.level();
		f[i++] = p.getHealth() / Math.max(1f, p.getMaxHealth());
		f[i++] = p.getFoodData().getFoodLevel() / 20f;
		f[i++] = p.getArmorValue() / 20f;
		f[i++] = p.getAirSupply() / 300f;
		f[i++] = p.onGround() ? 1 : 0;
		f[i++] = p.isInWater() ? 1 : 0;
		f[i++] = p.isInLava() ? 1 : 0;
		f[i++] = p.isOnFire() ? 1 : 0;
		double yaw = Math.toRadians(p.getYRot());
		f[i++] = (float) Math.sin(yaw);
		f[i++] = (float) Math.cos(yaw);
		f[i++] = p.getXRot() / 90f;
		Vec3 v = p.getDeltaMovement();
		f[i++] = clamp1(v.x);
		f[i++] = clamp1(v.y);
		f[i++] = clamp1(v.z);
		f[i++] = level.isBrightOutside() ? 1 : 0;
		f[i++] = p.getInventory().getSelectedSlot() / 8f;
		ItemStack held = p.getMainHandItem();
		f[i++] = held.isEmpty() ? 0 : 1;
		f[i++] = held.getItem() instanceof net.minecraft.world.item.BlockItem ? 1 : 0;

		HitResult hit = crosshair(p);
		boolean entity = hit instanceof EntityHitResult, block = !entity && hit.getType() == HitResult.Type.BLOCK;
		f[i++] = !entity && !block ? 1 : 0;
		f[i++] = block ? 1 : 0;
		f[i++] = entity ? 1 : 0;
		f[i++] = !entity && !block ? 1 : (float) (Math.sqrt(p.getEyePosition().distanceToSqr(hit.getLocation())) / REACH);
		f[i++] = hit instanceof EntityHitResult eh && eh.getEntity() instanceof Enemy ? 1 : 0;

		Entity hostile = null, passive = null;
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(ENTITY_RANGE), e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator())) {
			if (e instanceof Enemy) {
				if (hostile == null || p.distanceToSqr(e) < p.distanceToSqr(hostile)) hostile = e;
			} else if (passive == null || p.distanceToSqr(e) < p.distanceToSqr(passive)) {
				passive = e;
			}
		}
		i = relative(f, i, p, hostile, yaw);
		i = relative(f, i, p, passive, yaw);

		BlockPos feet = p.blockPosition();
		Direction d = p.getDirection();
		BlockPos[] around = {feet.below(), feet, feet.above(), feet.relative(d), feet.relative(d).above(), feet.relative(d).below(),
			feet.relative(d.getCounterClockWise()), feet.relative(d.getClockWise()), feet.relative(d.getOpposite())};
		for (BlockPos b : around) f[i++] = level.getBlockState(b).canBeReplaced() ? 0 : 1;
		f[i++] = level.getBlockState(feet.relative(d).below()).liquid() ? 1 : 0;
		f[i++] = level.getMaxLocalRawBrightness(feet) / 15f;
		return f;
	}

	/** present, dx, dy, dz, distance of an entity, turned so +z is where the player looks. */
	private static int relative(float[] f, int i, Player p, Entity e, double yaw) {
		if (e == null) {
			f[i] = 0;
			f[i + 1] = f[i + 2] = f[i + 3] = 0;
			f[i + 4] = 1;
			return i + 5;
		}
		double dx = e.getX() - p.getX(), dy = e.getY() - p.getY(), dz = e.getZ() - p.getZ();
		// Minecraft looks toward (-sin yaw, cos yaw); right is (-cos yaw, -sin yaw)
		double ahead = -Math.sin(yaw) * dx + Math.cos(yaw) * dz;
		double right = -Math.cos(yaw) * dx - Math.sin(yaw) * dz;
		f[i] = 1;
		f[i + 1] = (float) (right / ENTITY_RANGE);
		f[i + 2] = clamp1(dy / ENTITY_RANGE);
		f[i + 3] = (float) (ahead / ENTITY_RANGE);
		f[i + 4] = (float) Math.min(1, p.distanceTo(e) / ENTITY_RANGE);
		return i + 5;
	}

	private static float clamp1(double v) {
		return (float) Math.max(-1, Math.min(1, v));
	}

	static String id(BlockState s) {
		return shortId(BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString());
	}

	static String id(Entity e) {
		return shortId(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
	}

	static String id(ItemStack s) {
		return shortId(BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
	}

	/** "minecraft:stone" -> "stone"; other mods keep their namespace. */
	static String shortId(String id) {
		return id.startsWith("minecraft:") ? id.substring(10) : id;
	}

	static double round(double v) {
		return Math.round(v * 10) / 10.0;
	}

	private static JsonObject player(Player p) {
		Level level = p.level();
		JsonObject o = new JsonObject();
		JsonArray pos = new JsonArray();
		pos.add(round(p.getX()));
		pos.add(round(p.getY()));
		pos.add(round(p.getZ()));
		o.add("pos", pos);
		o.addProperty("yaw", round(wrap(p.getYRot())));
		o.addProperty("pitch", round(p.getXRot()));
		o.addProperty("facing", p.getDirection().getName());
		o.addProperty("health", round(p.getHealth()));
		o.addProperty("max_health", round(p.getMaxHealth()));
		o.addProperty("food", p.getFoodData().getFoodLevel());
		o.addProperty("armor", p.getArmorValue());
		o.addProperty("xp_level", p.experienceLevel);
		o.addProperty("air", p.getAirSupply());
		o.addProperty("on_ground", p.onGround());
		o.addProperty("in_water", p.isInWater());
		o.addProperty("in_lava", p.isInLava());
		o.addProperty("on_fire", p.isOnFire());
		o.addProperty("dimension", shortId(level.dimension().identifier().toString()));
		level.getBiome(p.blockPosition()).unwrapKey().ifPresent(k -> o.addProperty("biome", shortId(k.identifier().toString())));
		//? if >=26.1 {
		long time = level.getOverworldClockTime();
		//?} else {
		/*long time = level.getDayTime();
		*///?}
		o.addProperty("time_of_day", Math.floorMod(time, 24000L));
		o.addProperty("daytime", level.isBrightOutside());
		return o;
	}

	static float wrap(float yaw) {
		yaw %= 360f;
		if (yaw >= 180f) yaw -= 360f;
		if (yaw < -180f) yaw += 360f;
		return yaw;
	}

	/** The entity under the crosshair within reach, or null. */
	public static EntityHitResult entityHit(Player p, double reach) {
		Vec3 eye = p.getEyePosition();
		Vec3 end = eye.add(p.getViewVector(1f).scale(reach));
		AABB box = p.getBoundingBox().expandTowards(p.getViewVector(1f).scale(reach)).inflate(1);
		Entity best = null;
		Vec3 bestAt = null;
		double bestDist = reach * reach;
		for (Entity e : p.level().getEntities(p, box, e -> e.isPickable() && !e.isSpectator())) {
			AABB bb = e.getBoundingBox().inflate(e.getPickRadius());
			var hit = bb.clip(eye, end);
			if (bb.contains(eye)) {
				best = e;
				bestAt = eye;
				bestDist = 0;
			} else if (hit.isPresent()) {
				double d = eye.distanceToSqr(hit.get());
				if (d < bestDist) {
					best = e;
					bestAt = hit.get();
					bestDist = d;
				}
			}
		}
		return best == null ? null : new EntityHitResult(best, bestAt);
	}

	/** What's under the crosshair: the closer of the block and the entity in reach. */
	public static HitResult crosshair(Player p) {
		HitResult block = p.pick(REACH, 1f, false);
		EntityHitResult entity = entityHit(p, REACH);
		if (entity != null) {
			double de = p.getEyePosition().distanceToSqr(entity.getLocation());
			if (block.getType() == HitResult.Type.MISS || de < p.getEyePosition().distanceToSqr(block.getLocation())) return entity;
		}
		return block;
	}

	private static JsonObject lookingAt(Player p) {
		JsonObject o = new JsonObject();
		HitResult hit = crosshair(p);
		double dist = round(Math.sqrt(p.getEyePosition().distanceToSqr(hit.getLocation())));
		if (hit instanceof EntityHitResult eh) {
			o.addProperty("type", "entity");
			o.addProperty("id", id(eh.getEntity()));
			o.addProperty("distance", dist);
			if (eh.getEntity() instanceof LivingEntity le) o.addProperty("health", round(le.getHealth()));
		} else if (hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK) {
			o.addProperty("type", "block");
			o.addProperty("id", id(p.level().getBlockState(bh.getBlockPos())));
			o.addProperty("face", bh.getDirection().getName());
			o.addProperty("distance", dist);
		} else {
			o.addProperty("type", "nothing");
		}
		return o;
	}

	private static JsonArray entities(Player p) {
		List<Entity> list = new ArrayList<>(p.level().getEntities(p, p.getBoundingBox().inflate(ENTITY_RANGE),
			e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator()));
		list.sort(Comparator.comparingDouble(p::distanceToSqr));
		JsonArray out = new JsonArray();
		for (Entity e : list.subList(0, Math.min(12, list.size()))) {
			JsonObject o = new JsonObject();
			o.addProperty("id", id(e));
			if (e instanceof Player) o.addProperty("name", e.getName().getString());
			o.addProperty("dx", round(e.getX() - p.getX()));
			o.addProperty("dy", round(e.getY() - p.getY()));
			o.addProperty("dz", round(e.getZ() - p.getZ()));
			o.addProperty("distance", round(p.distanceTo(e)));
			o.addProperty("hostile", e instanceof Enemy);
			if (e instanceof LivingEntity le) o.addProperty("health", round(le.getHealth()));
			out.add(o);
		}
		return out;
	}

	private static JsonObject blocks(Player p) {
		Level level = p.level();
		BlockPos feet = p.blockPosition();
		Direction f = p.getDirection();
		JsonObject o = new JsonObject();
		o.addProperty("below", id(level.getBlockState(feet.below())));
		o.addProperty("feet", id(level.getBlockState(feet)));
		o.addProperty("above_head", id(level.getBlockState(feet.above(2))));
		o.addProperty("front_feet", id(level.getBlockState(feet.relative(f))));
		o.addProperty("front_head", id(level.getBlockState(feet.relative(f).above())));
		o.addProperty("front_below", id(level.getBlockState(feet.relative(f).below())));
		o.addProperty("left", id(level.getBlockState(feet.relative(f.getCounterClockWise()))));
		o.addProperty("right", id(level.getBlockState(feet.relative(f.getClockWise()))));
		o.addProperty("behind", id(level.getBlockState(feet.relative(f.getOpposite()))));

		// the closest few of each notable block within BLOCK_RANGE
		Map<String, BlockPos> nearest = new HashMap<>();
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -BLOCK_RANGE; dx <= BLOCK_RANGE; dx++) {
			for (int dy = -4; dy <= 4; dy++) {
				for (int dz = -BLOCK_RANGE; dz <= BLOCK_RANGE; dz++) {
					m.set(feet.getX() + dx, feet.getY() + dy, feet.getZ() + dz);
					String id = id(level.getBlockState(m));
					if (COMMON.contains(id)) continue;
					BlockPos old = nearest.get(id);
					if (old == null || old.distSqr(feet) > m.distSqr(feet)) nearest.put(id, m.immutable());
				}
			}
		}
		List<Map.Entry<String, BlockPos>> sorted = new ArrayList<>(nearest.entrySet());
		sorted.sort(Comparator.comparingDouble(e -> e.getValue().distSqr(feet)));
		JsonArray notable = new JsonArray();
		for (var e : sorted.subList(0, Math.min(16, sorted.size()))) {
			JsonObject b = new JsonObject();
			b.addProperty("id", e.getKey());
			b.addProperty("dx", e.getValue().getX() - feet.getX());
			b.addProperty("dy", e.getValue().getY() - feet.getY());
			b.addProperty("dz", e.getValue().getZ() - feet.getZ());
			notable.add(b);
		}
		o.add("nearby", notable);
		return o;
	}

	private static JsonObject inventory(Player p) {
		Inventory inv = p.getInventory();
		JsonObject o = new JsonObject();
		o.addProperty("selected_slot", inv.getSelectedSlot() + 1);
		o.addProperty("held", stackName(p.getMainHandItem()));
		JsonArray hotbar = new JsonArray();
		for (int i = 0; i < 9; i++) hotbar.add(stackName(inv.getItem(i)));
		o.add("hotbar", hotbar);
		JsonArray armor = new JsonArray();
		for (EquipmentSlot s : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			ItemStack st = p.getItemBySlot(s);
			if (!st.isEmpty()) armor.add(id(st));
		}
		o.add("armor", armor);
		Map<String, Integer> totals = new HashMap<>();
		for (int i = 9; i < 36; i++) {
			ItemStack st = inv.getItem(i);
			if (!st.isEmpty()) totals.merge(id(st), st.getCount(), Integer::sum);
		}
		JsonObject rest = new JsonObject();
		totals.forEach(rest::addProperty);
		o.add("other_items", rest);
		return o;
	}

	private static String stackName(ItemStack s) {
		return s.isEmpty() ? "empty" : s.getCount() > 1 ? id(s) + " x" + s.getCount() : id(s);
	}

	/** Every item the player carries, for the "Get items" reward. */
	public static int itemCount(Player p) {
		Inventory inv = p.getInventory();
		int n = 0;
		for (int i = 0; i < inv.getContainerSize(); i++) n += inv.getItem(i).getCount();
		return n;
	}
}
