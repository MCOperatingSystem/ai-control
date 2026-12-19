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
package net.kinggregv.aicontrol.graph;

/** Every kind of node in the editor. Inputs feed the AI what it sees, outputs are what it may do, rewards give or take points. */
public enum NodeType {
	// What the AI sees
	IN_PLAYER(Kind.INPUT, "player", "Player stats", "Position, view angle, health, hunger, XP, biome, time of day"),
	IN_LOOKING(Kind.INPUT, "looking_at", "Crosshair", "The block or mob under the crosshair and how far it is"),
	IN_ENTITIES(Kind.INPUT, "entities", "Nearby mobs", "Mobs, animals and players around, with where they are"),
	IN_BLOCKS(Kind.INPUT, "blocks", "Blocks around", "Blocks next to the player and notable blocks nearby (ores, logs, water...)"),
	IN_INVENTORY(Kind.INPUT, "inventory", "Inventory", "Hotbar, held item, armor and what's in the inventory"),
	IN_SCREEN(Kind.INPUT, "screen", "Screen", "A small picture of the game screen, for models that can see images"),
	IN_SOUND(Kind.INPUT, "sounds", "Sounds", "Sounds heard recently and where they came from"),
	IN_CHAT(Kind.INPUT, "chat", "Chat", "Chat messages since the last step (Local AI's leader reads them)"),

	// The AI itself (exactly one)
	AI(Kind.AI, "ai", "Local AI", "The model picked in the Local AI app"),

	// What the AI may do
	OUT_WALK(Kind.OUTPUT, "move", "Key: walk (WASD)", "W A S D for some ticks"),
	OUT_JUMP(Kind.OUTPUT, "jump", "Key: jump", "Space"),
	OUT_SNEAK(Kind.OUTPUT, "sneak", "Key: sneak", "Shift on or off"),
	OUT_SPRINT(Kind.OUTPUT, "sprint", "Key: sprint", "Sprint on or off"),
	OUT_LOOK(Kind.OUTPUT, "look", "Mouse: turn", "Move the mouse to turn by some degrees"),
	OUT_SNAP(Kind.OUTPUT, "snap_view", "Mouse: snap angle", "Turn instantly to an exact angle"),
	OUT_ATTACK(Kind.OUTPUT, "attack", "Mouse: left click", "Hit, or hold to mine"),
	OUT_USE(Kind.OUTPUT, "use", "Mouse: right click", "Place, use, eat, open; hold to keep using"),
	OUT_HOTBAR(Kind.OUTPUT, "hotbar", "Key: hotbar 1-9", "Pick a hotbar slot"),
	OUT_CHAT(Kind.OUTPUT, "chat", "Chat: talk", "Lets Local AI's leader write in chat, like a normal player"),

	// Points
	EV_HIT(Kind.REWARD, "hit_entity", "Hit a mob", 1),
	EV_KILL(Kind.REWARD, "kill_entity", "Kill a mob", 5),
	EV_DAMAGE(Kind.REWARD, "take_damage", "Get hurt", -1),
	EV_DIE(Kind.REWARD, "die", "Die", -10),
	EV_BREAK(Kind.REWARD, "break_block", "Break a block", 1),
	EV_PLACE(Kind.REWARD, "place_block", "Place a block", 1),
	EV_PICKUP(Kind.REWARD, "pick_up_item", "Get items", 1),
	EV_EAT(Kind.REWARD, "eat", "Eat", 1),
	EV_HEAL(Kind.REWARD, "heal", "Heal", 1),
	EV_XP(Kind.REWARD, "gain_xp", "Gain XP", 1),
	EV_EXPLORE(Kind.REWARD, "explore_chunk", "Enter a new chunk", 1),
	EV_SURVIVE(Kind.REWARD, "survive_minute", "Stay alive 1 minute", 1),
	EV_IDLE(Kind.REWARD, "stand_still", "Stand still 10 s", -1);

	public enum Kind { INPUT, AI, OUTPUT, REWARD }

	public final Kind kind;
	/** Name used in config files and sent to the AI (observation key, action name or reward event). */
	public final String key;
	public final String label;
	public final String description;
	public final int defaultPoints;

	NodeType(Kind kind, String key, String label, String description) {
		this.kind = kind;
		this.key = key;
		this.label = label;
		this.description = description;
		this.defaultPoints = 0;
	}

	NodeType(Kind kind, String key, String label, int defaultPoints) {
		this.kind = kind;
		this.key = key;
		this.label = label;
		this.description = (defaultPoints >= 0 ? "Gives points when the player does this" : "Takes points when this happens");
		this.defaultPoints = defaultPoints;
	}

	public static NodeType byKey(String key) {
		for (NodeType t : values()) if (t.key.equals(key)) return t;
		return null;
	}
}
