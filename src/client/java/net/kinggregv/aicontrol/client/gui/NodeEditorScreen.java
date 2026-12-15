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
package net.kinggregv.aicontrol.client.gui;

import java.util.ArrayList;
import java.util.List;
import net.kinggregv.aicontrol.Agent;
import net.kinggregv.aicontrol.Bridge;
import net.kinggregv.aicontrol.Config;
import net.kinggregv.aicontrol.client.AiControlClient;
import net.kinggregv.aicontrol.client.Compat;
import net.kinggregv.aicontrol.graph.Graph;
import net.kinggregv.aicontrol.graph.NodeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/**
 * The node editor, in the style of Audio Nodes: what the AI sees (inputs) wires into the Local AI
 * node's "See" port, reward nodes into its "Score" port, and its "Do" port wires to the keyboard and
 * mouse outputs it may use. Drag nodes to move them, drag from a node's right dot to wire it, right
 * click a node to remove it (or its left dot to unplug it), drag the background to pan.
 */
public final class NodeEditorScreen extends Screen {
	// Audio Nodes' dark theme
	static final int CANVAS = 0xFF18181C, BACK = 0xFF202024, PANEL = 0xFF28282E, RAISED = 0xFF34343C, RAISED2 = 0xFF3E3E46,
		BORDER = 0xFF4E4E58, TEXT = 0xFFE6E6EA, DIM = 0xFF9696A0, HINT = 0xFF6E6E78, ACCENT = 0xFF3D7BE0, GOOD = 0xFF6EC878,
		BAD = 0xFFF06464, WARN = 0xFFEBAA46, PURPLE = 0xFFA77BEA;

	private static final int TOP = 48, PALETTE_W = 112, BOTTOM = 14, ROW = 11;
	private static final int NODE_W = 112, HEADER = 12, PORT = 3;

	private final Screen parent;
	private final Graph graph = Config.graph;
	private float panX, panY;
	private float zoom = 1f;
	private boolean fitted;
	private boolean resetArmed;
	private Graph.Node dragNode;
	private int dragDX, dragDY;
	private Graph.Node wireFrom;
	private boolean panning;
	private int mouseX, mouseY;
	private int paletteScroll;
	private Button modeButton, speedButton, startButton;
	private String localAi = "Looking for Local AI…";
	private int localAiColor = DIM;

	public NodeEditorScreen(Screen parent) {
		super(Component.literal("AI Control"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		int x = PALETTE_W + 4;
		int doneW = 40, startW = 44, speedW = 86;
		int modeW = Math.max(90, width - x - 4 - doneW - startW - speedW - 12);
		modeButton = addRenderableWidget(Button.builder(Component.literal(""), b -> {
			if (AiControlClient.running()) return;
			Config.mode = Config.mode.next();
			Config.save();
			refresh();
		}).bounds(x, 3, modeW, 20).build());
		speedButton = addRenderableWidget(Button.builder(Component.literal(""), b -> {
			int[] speeds = {10, 20, 40, 60};
			int i = 0;
			while (i < speeds.length && speeds[i] <= Config.stepTicks) i++;
			Config.stepTicks = speeds[i % speeds.length];
			Config.save();
			refresh();
		}).bounds(x + modeW + 4, 3, speedW, 20).build());
		startButton = addRenderableWidget(Button.builder(Component.literal(""), b -> {
			Config.save();
			AiControlClient.toggle(minecraft);
			refresh();
		}).bounds(x + modeW + speedW + 8, 3, startW, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + modeW + speedW + startW + 12, 3, doneW, 20).build());

		addRenderableWidget(Button.builder(Component.literal("Reset nodes"), b -> {
			// two clicks, so it can't happen by accident
			if (!resetArmed) {
				resetArmed = true;
				b.setMessage(Component.literal("Sure? Click again"));
				return;
			}
			resetArmed = false;
			b.setMessage(Component.literal("Reset nodes"));
			Config.graph = Graph.defaults();
			Compat.setScreen(minecraft, new NodeEditorScreen(parent));
			Config.save();
		}).bounds(4, height - BOTTOM - 22, PALETTE_W - 9, 18).build());

		EditBox goal = new EditBox(font, x + 30, 26, width - x - 34, 18, Component.literal("Goal"));
		goal.setMaxLength(300);
		goal.setValue(Config.goal);
		goal.setHint(Component.literal("Optional: tell the AI what to do, like \"collect wood and build a hut\""));
		goal.setResponder(s -> {
			Config.goal = s;
			Config.save();
		});
		addRenderableWidget(goal);
		refresh();
		if (!fitted) {
			fit();
			fitted = true;
		}

		new Bridge().status().thenAccept(s -> Minecraft.getInstance().execute(() -> {
			if (s.ready()) {
				localAi = "Local AI ready" + (s.model().isBlank() ? "" : ": " + s.model());
				localAiColor = GOOD;
			} else {
				localAi = s.reason().isBlank() ? "Open Local AI and pick a model" : s.reason();
				localAiColor = s.reachable() ? WARN : BAD;
			}
		}));
	}

	private void refresh() {
		boolean running = AiControlClient.running();
		modeButton.setMessage(Component.literal("Mode: " + Config.mode.label));
		modeButton.active = !running;
		speedButton.setMessage(Component.literal("Ask every " + (Config.stepTicks / 20.0 + "").replace(".0", "") + " s"));
		startButton.setMessage(Component.literal(running ? "Stop" : "Start"));
	}

	@Override
	public void tick() {
		refresh();
	}

	@Override
	public void onClose() {
		Config.save();
		Compat.setScreen(minecraft, parent);
	}

	// ---- geometry ---------------------------------------------------------------------------

	private float originX() {
		return PALETTE_W + (width - PALETTE_W) / 2f + panX;
	}

	private float originY() {
		return TOP + (height - TOP - BOTTOM) / 2f + panY;
	}

	/** Screen position to canvas position (the canvas can be panned and zoomed). */
	private int cx(double x) {
		return (int) Math.floor((x - originX()) / zoom);
	}

	private int cy(double y) {
		return (int) Math.floor((y - originY()) / zoom);
	}

	/** Zooms and pans so every node fits on screen. */
	private void fit() {
		if (graph.nodes.isEmpty()) return;
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
		for (Graph.Node n : graph.nodes) {
			minX = Math.min(minX, n.x - 8);
			minY = Math.min(minY, n.y - 8);
			maxX = Math.max(maxX, n.x + NODE_W + 8);
			maxY = Math.max(maxY, n.y + nodeH(n) + 8);
		}
		float w = width - PALETTE_W, h = height - TOP - BOTTOM;
		zoom = Math.clamp(Math.min(w / (maxX - minX), h / (maxY - minY)), 0.35f, 1f);
		panX = -(minX + maxX) / 2f * zoom;
		panY = -(minY + maxY) / 2f * zoom;
	}

	private static int nodeH(Graph.Node n) {
		return n.type == NodeType.AI ? HEADER + 3 * ROW + 4 : HEADER + ROW + 2;
	}

	private static int nx(Graph.Node n) {
		return n.x;
	}

	private static int ny(Graph.Node n) {
		return n.y;
	}

	private static boolean hasIn(Graph.Node n) {
		return n.type.kind == NodeType.Kind.AI || n.type.kind == NodeType.Kind.OUTPUT;
	}

	private static boolean hasOut(Graph.Node n) {
		return n.type.kind != NodeType.Kind.OUTPUT;
	}

	/** Centre of an input port: the AI node has "See" (0) and "Score" (1), the others one. */
	private int[] inPort(Graph.Node n, int port) {
		if (n.type == NodeType.AI) return new int[] {nx(n), ny(n) + HEADER + port * ROW + ROW / 2 + 1};
		return new int[] {nx(n), ny(n) + nodeH(n) / 2};
	}

	private int[] outPort(Graph.Node n) {
		return new int[] {nx(n) + NODE_W, ny(n) + (n.type == NodeType.AI ? HEADER + ROW / 2 + 1 : nodeH(n) / 2)};
	}

	static int color(NodeType.Kind k) {
		return switch (k) {
			case INPUT -> GOOD;
			case AI -> ACCENT;
			case OUTPUT -> WARN;
			case REWARD -> PURPLE;
		};
	}

	private Graph.Node nodeAt(int x, int y) {
		for (int i = graph.nodes.size() - 1; i >= 0; i--) {
			Graph.Node n = graph.nodes.get(i);
			if (x >= nx(n) - PORT && x <= nx(n) + NODE_W + PORT && y >= ny(n) && y < ny(n) + nodeH(n)) return n;
		}
		return null;
	}

	private static boolean near(int[] p, int x, int y) {
		return Math.abs(p[0] - x) <= PORT + 2 && Math.abs(p[1] - y) <= PORT + 2;
	}

	// ---- palette ----------------------------------------------------------------------------

	private record Entry(String header, NodeType type) {}

	private static List<Entry> palette() {
		List<Entry> out = new ArrayList<>();
		NodeType.Kind last = null;
		for (NodeType t : NodeType.values()) {
			if (t == NodeType.AI) continue;
			if (t.kind != last) {
				last = t.kind;
				out.add(new Entry(switch (t.kind) {
					case INPUT -> "AI SEES";
					case OUTPUT -> "AI DOES";
					case REWARD -> "POINTS";
					default -> "";
				}, null));
			}
			out.add(new Entry(null, t));
		}
		return out;
	}

	private Entry paletteAt(int x, int y) {
		if (x >= PALETTE_W || y < TOP + 2 || y >= height - BOTTOM - 24) return null;
		int i = (y - TOP - 2 + paletteScroll) / ROW;
		List<Entry> p = palette();
		return i >= 0 && i < p.size() ? p.get(i) : null;
	}

	private void addFromPalette(NodeType t) {
		// next to the AI node, on the side where that kind lives, a little below the last one of its kind
		Graph.Node ai = graph.ai();
		int x = switch (t.kind) {
			case INPUT -> ai.x - 190;
			case OUTPUT -> ai.x + 150;
			default -> ai.x - 120;
		};
		int y = ai.y;
		for (Graph.Node n : graph.nodes) if (n.type.kind == t.kind) y = Math.max(y, n.y + nodeH(n) + 8);
		Graph.Node n = graph.add(t, x, y);
		if (t.kind == NodeType.Kind.OUTPUT) graph.connect(ai, n);
		else graph.connect(n, ai);
		Config.save();
	}

	// ---- drawing ----------------------------------------------------------------------------

	//? if >=26.4 {
	/*@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		drawEditor(new Draw(g), mouseX, mouseY);
	}
	*///?} else if >=26.1 {
	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
		drawEditor(new Draw(g), mx, my);
	}
	//?} else {
	/*@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
		drawEditor(new Draw(g), mx, my);
	}
	*///?}

	private void drawEditor(Draw d, int mx, int my) {
		mouseX = mx;
		mouseY = my;
		d.fill(0, 0, width, height, CANVAS);

		// dotted grid
		float step = 16 * zoom;
		float ox = (float) (((originX() - PALETTE_W) % step + step) % step), oy = (float) (((originY() - TOP) % step + step) % step);
		for (float gx = PALETTE_W + ox; gx < width; gx += step) {
			for (float gy = TOP + oy; gy < height - BOTTOM; gy += step) d.fill((int) gx, (int) gy, (int) gx + 1, (int) gy + 1, 0xFF2A2A30);
		}

		int cmx = cx(mx), cmy = cy(my);
		d.clip(PALETTE_W, TOP, width, height - BOTTOM);
		d.push(originX(), originY(), zoom);
		for (Graph.Link l : graph.links) {
			Graph.Node a = graph.get(l.from()), b = graph.get(l.to());
			if (a == null || b == null) continue;
			int[] p = outPort(a), q = inPort(b, l.port());
			wire(d, p[0], p[1], q[0], q[1], color(a.type.kind));
		}
		if (wireFrom != null) {
			int[] p = outPort(wireFrom);
			wire(d, p[0], p[1], cmx, cmy, TEXT);
		}
		for (Graph.Node n : graph.nodes) drawNode(d, n, cmx, cmy);
		d.pop();
		d.unclip();

		// palette
		d.fill(0, 0, PALETTE_W, height, PANEL);
		d.fill(PALETTE_W - 1, 0, PALETTE_W, height, BORDER);
		d.text(font, "AI Control", 6, 8, TEXT);
		d.text(font, "Add nodes:", 6, TOP - 12, HINT);
		d.clip(0, TOP, PALETTE_W - 1, height - BOTTOM - 24);
		int y = TOP + 2 - paletteScroll;
		Entry hover = paletteAt(mx, my);
		for (Entry e : palette()) {
			if (e.header() != null) {
				d.text(font, e.header(), 6, y + 2, HINT);
			} else {
				if (hover != null && hover.type() == e.type()) d.fill(2, y, PALETTE_W - 3, y + ROW, RAISED);
				d.fill(6, y + 3, 10, y + 7, color(e.type().kind));
				d.text(font, font.plainSubstrByWidth(e.type().label, PALETTE_W - 20), 14, y + 2, TEXT);
			}
			y += ROW;
		}
		d.unclip();

		// top bar
		d.fill(PALETTE_W, 0, width, TOP, BACK);
		d.fill(PALETTE_W, TOP - 1, width, TOP, BORDER);
		d.text(font, "Goal:", PALETTE_W + 4, 31, DIM);

		// status line
		d.fill(0, height - BOTTOM, width, height, BACK);
		d.fill(0, height - BOTTOM, width, height - BOTTOM + 1, BORDER);
		String status;
		int statusColor = DIM;
		Graph.Node over = mx >= PALETTE_W && my >= TOP && my < height - BOTTOM ? nodeAt(cmx, cmy) : null;
		Agent agent = AiControlClient.agent();
		if (hover != null && hover.type() != null) {
			status = "Click to add: " + hover.type().description;
		} else if (over != null) {
			status = over.type.label + ": " + over.type.description
				+ (over.type.kind == NodeType.Kind.REWARD ? "  (scroll or click - + to change points)" : "")
				+ (over.type == NodeType.AI ? "" : "  · right click removes it");
		} else if (agent != null) {
			status = switch (agent.state()) {
				case CONNECTING -> "Connecting to Local AI…";
				case RUNNING -> "Running · score " + Math.round(agent.score()) + (agent.thought().isBlank() ? "" : " · " + agent.thought());
				case FAILED -> agent.problem();
				case STOPPED -> "Stopped";
			};
			statusColor = agent.state() == Agent.State.FAILED ? BAD : TEXT;
		} else {
			status = "Drag from a right dot to wire. Scroll to zoom, drag the background to move. Only wired nodes count. J starts/stops the AI.";
		}
		d.text(font, font.plainSubstrByWidth(status, width - 8), 4, height - BOTTOM + 3, statusColor);
	}

	private void drawNode(Draw d, Graph.Node n, int mx, int my) {
		int x = nx(n), y = ny(n), h = nodeH(n);
		int c = color(n.type.kind);
		boolean live = graph.connected(n);
		d.box(x, y, x + NODE_W, y + h, RAISED, n == dragNode ? TEXT : BORDER);
		d.fill(x + 1, y + 1, x + NODE_W - 1, y + HEADER, live ? (c & 0x00FFFFFF) | 0xB0000000 : RAISED2);
		d.text(font, font.plainSubstrByWidth(n.type.label, NODE_W - 6), x + 4, y + 2, TEXT);

		int by = y + HEADER + 2;
		switch (n.type.kind) {
			case AI -> {
				d.text(font, "See", x + 7, by, DIM);
				d.text(font, "Score", x + 7, by + ROW, DIM);
				d.text(font, "Do", x + NODE_W - 7 - font.width("Do"), by, DIM);
				Agent a = AiControlClient.agent();
				String line = a != null && a.state() == Agent.State.RUNNING ? "score " + Math.round(a.score()) : localAi;
				d.text(font, font.plainSubstrByWidth(line, NODE_W - 8), x + 4, by + 2 * ROW, a != null ? TEXT : localAiColor);
			}
			case REWARD -> {
				String pts = (n.points > 0 ? "+" : "") + n.points + " points";
				d.box(x + 4, by - 1, x + 14, by + 9, hoverMinus(n, mx, my) ? RAISED2 : PANEL, BORDER);
				d.text(font, "-", x + 7, by, TEXT);
				d.text(font, pts, x + 18, by, n.points > 0 ? GOOD : n.points < 0 ? BAD : DIM);
				d.box(x + NODE_W - 22, by - 1, x + NODE_W - 12, by + 9, hoverPlus(n, mx, my) ? RAISED2 : PANEL, BORDER);
				d.text(font, "+", x + NODE_W - 19, by, TEXT);
			}
			default -> d.text(font, font.plainSubstrByWidth(n.type.key, NODE_W - 10), x + 6, by, HINT);
		}

		if (hasIn(n)) {
			int ports = n.type == NodeType.AI ? 2 : 1;
			for (int i = 0; i < ports; i++) {
				int[] p = inPort(n, i);
				port(d, p, near(p, mx, my) ? TEXT : (n.type == NodeType.AI ? (i == 0 ? GOOD : PURPLE) : c));
			}
		}
		if (hasOut(n)) {
			int[] p = outPort(n);
			port(d, p, near(p, mx, my) ? TEXT : c);
		}
	}

	private static void port(Draw d, int[] p, int color) {
		d.fill(p[0] - PORT, p[1] - PORT + 1, p[0] + PORT, p[1] + PORT - 1, 0xFF101012);
		d.fill(p[0] - PORT + 1, p[1] - PORT, p[0] + PORT - 1, p[1] + PORT, 0xFF101012);
		d.fill(p[0] - PORT + 1, p[1] - PORT + 1, p[0] + PORT - 1, p[1] + PORT - 1, color);
	}

	/** A cable from (ax, ay) to (bx, by), drawn as a curve of small squares. */
	private static void wire(Draw d, int ax, int ay, int bx, int by, int color) {
		double dx = Math.max(30, Math.abs(bx - ax) / 2.0);
		double len = Math.hypot(bx - ax, by - ay) + dx;
		int steps = (int) Math.max(16, len / 1.5);
		for (int i = 0; i <= steps; i++) {
			double t = i / (double) steps, u = 1 - t;
			double x = u * u * u * ax + 3 * u * u * t * (ax + dx) + 3 * u * t * t * (bx - dx) + t * t * t * bx;
			double y = u * u * u * ay + 3 * u * u * t * ay + 3 * u * t * t * by + t * t * t * by;
			int px = (int) Math.round(x), py = (int) Math.round(y);
			d.fill(px - 1, py - 1, px + 1, py + 1, color);
		}
	}

	private boolean hoverMinus(Graph.Node n, int mx, int my) {
		int x = nx(n), by = ny(n) + HEADER + 2;
		return n.type.kind == NodeType.Kind.REWARD && mx >= x + 4 && mx < x + 14 && my >= by - 1 && my < by + 9;
	}

	private boolean hoverPlus(Graph.Node n, int mx, int my) {
		int x = nx(n), by = ny(n) + HEADER + 2;
		return n.type.kind == NodeType.Kind.REWARD && mx >= x + NODE_W - 22 && mx < x + NODE_W - 12 && my >= by - 1 && my < by + 9;
	}

	// ---- input ------------------------------------------------------------------------------

	@Override
	public void mouseMoved(double x, double y) {
		mouseX = (int) x;
		mouseY = (int) y;
		super.mouseMoved(x, y);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		int x = (int) event.x(), y = (int) event.y();
		if (y < TOP || y >= height - BOTTOM) return false;
		Entry e = paletteAt(x, y);
		if (x < PALETTE_W) {
			if (e != null && e.type() != null && event.button() == 0) addFromPalette(e.type());
			return true;
		}
		x = cx(event.x());
		y = cy(event.y());
		Graph.Node n = nodeAt(x, y);
		if (n == null) {
			panning = true;
			return true;
		}
		boolean shift = minecraft.hasShiftDown();
		if (event.button() == 1) {
			if (hasIn(n)) {
				int ports = n.type == NodeType.AI ? 2 : 1;
				for (int i = 0; i < ports; i++) {
					if (near(inPort(n, i), x, y)) {
						final int port = i;
						graph.links.removeIf(l -> l.to() == n.id && l.port() == port);
						Config.save();
						return true;
					}
				}
			}
			graph.remove(n);
			Config.save();
			return true;
		}
		if (event.button() != 0) return true;
		if (hasOut(n) && near(outPort(n), x, y)) {
			wireFrom = n;
			return true;
		}
		if (hoverMinus(n, x, y) || hoverPlus(n, x, y)) {
			n.points = Math.max(-1000, Math.min(1000, n.points + (hoverPlus(n, x, y) ? 1 : -1) * (shift ? 10 : 1)));
			Config.save();
			return true;
		}
		dragNode = n;
		dragDX = x - nx(n);
		dragDY = y - ny(n);
		graph.nodes.remove(n);
		graph.nodes.add(n); // to the front
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragNode != null) {
			dragNode.x = cx(event.x()) - dragDX;
			dragNode.y = cy(event.y()) - dragDY;
			return true;
		}
		if (panning) {
			panX += (float) dx;
			panY += (float) dy;
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (wireFrom != null) {
			Graph.Node target = nodeAt(cx(event.x()), cy(event.y()));
			if (target != null && target != wireFrom) {
				// a wire dropped "backwards" (from an input node's dot onto an output) still goes the right way
				if (!graph.connect(wireFrom, target)) graph.connect(target, wireFrom);
				Config.save();
			}
			wireFrom = null;
			return true;
		}
		if (dragNode != null) {
			dragNode = null;
			Config.save();
			return true;
		}
		panning = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		if (x < PALETTE_W) {
			int max = Math.max(0, palette().size() * ROW - (height - TOP - BOTTOM - 28));
			paletteScroll = Math.max(0, Math.min(max, paletteScroll - (int) Math.signum(sy) * ROW * 2));
			return true;
		}
		if (y < TOP || y >= height - BOTTOM) return super.mouseScrolled(x, y, sx, sy);
		Graph.Node n = nodeAt(cx(x), cy(y));
		if (n != null && n.type.kind == NodeType.Kind.REWARD && sy != 0) {
			n.points = Math.max(-1000, Math.min(1000, n.points + (int) Math.signum(sy) * (minecraft.hasShiftDown() ? 10 : 1)));
			Config.save();
			return true;
		}
		if (sy != 0) {
			// zoom around the mouse
			int ax = cx(x), ay = cy(y);
			zoom = Math.clamp(zoom * (sy > 0 ? 1.15f : 1 / 1.15f), 0.35f, 2f);
			panX += (float) (x - (originX() + ax * zoom));
			panY += (float) (y - (originY() + ay * zoom));
			return true;
		}
		return super.mouseScrolled(x, y, sx, sy);
	}
}
