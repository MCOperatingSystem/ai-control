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

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The node setup: inputs wired into the AI's "See" port, reward nodes into its "Score" port,
 * and its "Do" port wired to the outputs it may use. Only what is wired counts.
 */
public final class Graph {
	public static final int PORT_SEE = 0;
	public static final int PORT_SCORE = 1;

	public static final class Node {
		public final int id;
		public final NodeType type;
		public int x, y;
		public int points;

		public Node(int id, NodeType type, int x, int y) {
			this.id = id;
			this.type = type;
			this.x = x;
			this.y = y;
			this.points = type.defaultPoints;
		}
	}

	/** A wire from one node's output to another node's input port. */
	public record Link(int from, int to, int port) {}

	public final List<Node> nodes = new ArrayList<>();
	public final List<Link> links = new ArrayList<>();
	private int nextId = 1;

	public Node add(NodeType type, int x, int y) {
		if (type == NodeType.AI && ai() != null) return ai();
		Node n = new Node(nextId++, type, x, y);
		nodes.add(n);
		return n;
	}

	public void remove(Node n) {
		if (n.type == NodeType.AI) return; // the AI node always stays
		nodes.remove(n);
		links.removeIf(l -> l.from == n.id || l.to == n.id);
	}

	public Node get(int id) {
		for (Node n : nodes) if (n.id == id) return n;
		return null;
	}

	public Node ai() {
		for (Node n : nodes) if (n.type == NodeType.AI) return n;
		return null;
	}

	/** The input port a wire from {@code from} lands on at {@code to}, or -1 if they can't be wired. */
	public static int portFor(Node from, Node to) {
		return switch (from.type.kind) {
			case INPUT -> to.type.kind == NodeType.Kind.AI ? PORT_SEE : -1;
			case REWARD -> to.type.kind == NodeType.Kind.AI ? PORT_SCORE : -1;
			case AI -> to.type.kind == NodeType.Kind.OUTPUT ? 0 : -1;
			case OUTPUT -> -1;
		};
	}

	public boolean connect(Node from, Node to) {
		int port = portFor(from, to);
		if (port < 0) return false;
		Link l = new Link(from.id, to.id, port);
		if (links.contains(l)) return false;
		links.add(l);
		return true;
	}

	public boolean connected(Node n) {
		for (Link l : links) if (l.from == n.id || l.to == n.id) return true;
		return false;
	}

	/** Inputs wired into the AI. */
	public Set<NodeType> inputs() {
		Set<NodeType> out = EnumSet.noneOf(NodeType.class);
		for (Link l : links) {
			Node a = get(l.from), b = get(l.to);
			if (a != null && b != null && a.type.kind == NodeType.Kind.INPUT && b.type == NodeType.AI) out.add(a.type);
		}
		return out;
	}

	/** Outputs the AI is wired to. */
	public Set<NodeType> outputs() {
		Set<NodeType> out = EnumSet.noneOf(NodeType.class);
		for (Link l : links) {
			Node a = get(l.from), b = get(l.to);
			if (a != null && b != null && a.type == NodeType.AI && b.type.kind == NodeType.Kind.OUTPUT) out.add(b.type);
		}
		return out;
	}

	/** Points per reward event, for reward nodes wired into the AI (several nodes of one kind add up). */
	public Map<NodeType, Integer> rewards() {
		Map<NodeType, Integer> out = new LinkedHashMap<>();
		for (Link l : links) {
			Node a = get(l.from), b = get(l.to);
			if (a != null && b != null && a.type.kind == NodeType.Kind.REWARD && b.type == NodeType.AI) {
				out.merge(a.type, a.points, Integer::sum);
			}
		}
		return out;
	}

	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		JsonArray ns = new JsonArray();
		for (Node n : nodes) {
			JsonObject j = new JsonObject();
			j.addProperty("id", n.id);
			j.addProperty("type", n.type.key);
			j.addProperty("x", n.x);
			j.addProperty("y", n.y);
			if (n.type.kind == NodeType.Kind.REWARD) j.addProperty("points", n.points);
			ns.add(j);
		}
		JsonArray ls = new JsonArray();
		for (Link l : links) {
			JsonObject j = new JsonObject();
			j.addProperty("from", l.from);
			j.addProperty("to", l.to);
			j.addProperty("port", l.port);
			ls.add(j);
		}
		o.add("nodes", ns);
		o.add("links", ls);
		return o;
	}

	public static Graph fromJson(JsonObject o) {
		Graph g = new Graph();
		for (JsonElement e : o.getAsJsonArray("nodes")) {
			JsonObject j = e.getAsJsonObject();
			NodeType t = NodeType.byKey(j.get("type").getAsString());
			if (t == null || (t == NodeType.AI && g.ai() != null)) continue;
			Node n = new Node(j.get("id").getAsInt(), t, j.get("x").getAsInt(), j.get("y").getAsInt());
			if (j.has("points")) n.points = j.get("points").getAsInt();
			g.nodes.add(n);
			g.nextId = Math.max(g.nextId, n.id + 1);
		}
		if (g.ai() == null) g.add(NodeType.AI, 0, 0);
		for (JsonElement e : o.getAsJsonArray("links")) {
			JsonObject j = e.getAsJsonObject();
			Node a = g.get(j.get("from").getAsInt()), b = g.get(j.get("to").getAsInt());
			if (a != null && b != null) g.connect(a, b);
		}
		return g;
	}

	/** The setup a new player starts with: game inputs, keyboard and mouse outputs, and the usual rewards. */
	public static Graph defaults() {
		Graph g = new Graph();
		Node ai = g.add(NodeType.AI, 0, 0);
		NodeType[] ins = {NodeType.IN_PLAYER, NodeType.IN_LOOKING, NodeType.IN_ENTITIES, NodeType.IN_BLOCKS, NodeType.IN_INVENTORY, NodeType.IN_CHAT};
		for (int i = 0; i < ins.length; i++) g.connect(g.add(ins[i], -190, -150 + i * 34), ai);
		NodeType[] outs = {NodeType.OUT_WALK, NodeType.OUT_JUMP, NodeType.OUT_SNEAK, NodeType.OUT_SPRINT, NodeType.OUT_LOOK,
			NodeType.OUT_ATTACK, NodeType.OUT_USE, NodeType.OUT_HOTBAR, NodeType.OUT_CHAT};
		for (int i = 0; i < outs.length; i++) g.connect(ai, g.add(outs[i], 140, -130 + i * 30));
		NodeType[] evs = {NodeType.EV_HIT, NodeType.EV_KILL, NodeType.EV_DAMAGE, NodeType.EV_DIE, NodeType.EV_BREAK, NodeType.EV_PLACE};
		for (int i = 0; i < evs.length; i++) g.connect(g.add(evs[i], -330 + (i % 2) * 140, 70 + (i / 2) * 40), ai);
		return g;
	}
}
