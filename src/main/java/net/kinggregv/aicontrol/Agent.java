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
package net.kinggregv.aicontrol;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.kinggregv.aicontrol.game.Actions;
import net.kinggregv.aicontrol.game.Observer;
import net.kinggregv.aicontrol.game.RewardTracker;
import net.kinggregv.aicontrol.graph.Graph;
import net.kinggregv.aicontrol.graph.NodeType;
import net.minecraft.world.entity.player.Player;

/**
 * One AI session: connects to the Local AI app, sends what the player sees, runs the actions that
 * come back (or, in watch mode, reports what the human did), and scores events with the reward nodes.
 * Ticked from the thread that owns the player (client thread for your player, server thread for the bot).
 */
public final class Agent {
	public enum State { CONNECTING, RUNNING, FAILED, STOPPED }

	private final Bridge bridge = new Bridge();
	public final Config.Mode mode;
	private final Set<NodeType> inputs;
	private final Set<NodeType> outputs;
	private final Map<NodeType, Integer> rewards;
	private final int stepTicks;
	private final String goal;
	public final Actions.Runner runner = new Actions.Runner();
	public final RewardTracker tracker;
	private final EpisodeLog log;
	/** Shows a short line to the player (called from any thread). */
	private final Consumer<String> say;

	private volatile State state = State.CONNECTING;
	private volatile String session;
	private volatile String problem = "";
	private volatile String model = "";
	private volatile String thought = "";
	private volatile String skill = "";
	private volatile boolean waiting;
	private volatile double score;
	private int sinceStep;
	private long steps;
	private int episode = 1;
	private final List<JsonObject> recent = new ArrayList<>();
	private final List<JsonObject> heldRewards = new ArrayList<>();
	private JsonObject watchObservation;

	/** Extra observation parts only the client has (screen, sounds), or null. */
	public Supplier<JsonObject> extras;
	/** Watch mode: what the human did since the last call. */
	public Supplier<JsonArray> humanActions;
	/** Writes a line in the game chat as the AI (called from any thread), or null when it can't. */
	public Consumer<String> talk;

	public Agent(Config.Mode mode, Graph graph, Consumer<String> say) {
		this.mode = mode;
		this.inputs = graph.inputs();
		this.outputs = graph.outputs();
		this.rewards = graph.rewards();
		this.stepTicks = Config.stepTicks;
		this.goal = Config.goal;
		this.say = say;
		this.log = new EpisodeLog(mode.key);
		this.tracker = new RewardTracker(this::reward);
		connect();
	}

	public State state() {
		return state;
	}

	public String problem() {
		return problem;
	}

	public String model() {
		return model;
	}

	public String thought() {
		return thought;
	}

	/** The Local AI bot playing now ("fight", "farm"...), or "" before Local AI said. */
	public String skill() {
		return skill;
	}

	public double score() {
		return score;
	}

	public boolean waiting() {
		return waiting;
	}

	public Set<NodeType> outputs() {
		return outputs;
	}

	private void connect() {
		bridge.status().thenCompose(s -> {
			if (!s.reachable() || !s.ready()) {
				throw new IllegalStateException(s.reason().isBlank() ? "Local AI isn't ready. Open Local AI and pick a model." : s.reason());
			}
			model = s.model();
			JsonObject body = new JsonObject();
			body.addProperty("game", "minecraft");
			body.addProperty("mode", mode == Config.Mode.WATCH ? "watch" : "play");
			body.addProperty("goal", goalText());
			body.add("actions", Actions.declare(outputs));
			body.addProperty("chat", canTalk());
			return bridge.post("/v1/session", body, Duration.ofSeconds(15));
		}).whenComplete((resp, err) -> {
			if (state == State.STOPPED) return;
			if (err != null || resp == null || !resp.has("session")) {
				fail(err != null ? message(err) : "Local AI didn't start a session.");
				return;
			}
			session = resp.get("session").getAsString();
			state = State.RUNNING;
			JsonObject start = new JsonObject();
			start.addProperty("mode", mode.key);
			start.addProperty("model", model);
			start.addProperty("goal", goalText());
			log.write("start", start);
			say.accept((mode == Config.Mode.WATCH ? "AI is watching you" : "AI is playing") + (model.isBlank() ? "" : " (" + model + ")"));
		});
	}

	/** The goal sent to the AI: the player's own words plus how points are earned. */
	private String goalText() {
		StringBuilder b = new StringBuilder();
		if (!goal.isBlank()) b.append(goal.trim()).append(' ');
		b.append(mode == Config.Mode.WATCH
			? "You are watching a human play Minecraft. Learn which actions lead to points and which lose points; don't assume everything the human does is good."
			: "You control a Minecraft player. Get as many points as you can.");
		if (!rewards.isEmpty()) {
			b.append(" Points:");
			rewards.forEach((t, p) -> b.append(' ').append(t.label.toLowerCase()).append(' ').append(p > 0 ? "+" : "").append(p).append(','));
			b.setLength(b.length() - 1);
			b.append('.');
		}
		return b.toString();
	}

	private boolean canTalk() {
		return mode != Config.Mode.WATCH && outputs.contains(NodeType.OUT_CHAT);
	}

	private void fail(String why) {
		problem = why;
		state = State.FAILED;
		say.accept("AI stopped: " + why);
	}

	private static String message(Throwable t) {
		while (t.getCause() != null && t.getMessage() != null && t.getMessage().contains("Exception")) t = t.getCause();
		while (t.getCause() != null && (t.getMessage() == null || t instanceof java.util.concurrent.CompletionException)) t = t.getCause();
		String m = t.getMessage();
		if (t instanceof java.net.ConnectException || t instanceof java.net.http.HttpConnectTimeoutException) {
			return "The Local AI app isn't running on this PC.";
		}
		return m == null || m.isBlank() ? t.getClass().getSimpleName() : m;
	}

	/** Called every tick with the player the AI plays or watches. */
	public void tick(Player p) {
		if (state == State.STOPPED || state == State.FAILED) return;
		tracker.tick(p);
		if (state != State.RUNNING) return;
		sinceStep++;
		if (mode == Config.Mode.WATCH) {
			if (watchObservation == null) {
				watchObservation = observe(p);
				sinceStep = 0;
			} else if (sinceStep >= stepTicks) {
				sendWatch(humanActions != null ? humanActions.get() : new JsonArray());
				watchObservation = observe(p);
				sinceStep = 0;
			}
		} else if (!waiting && (runner.idle() || sinceStep >= stepTicks * 3)) {
			act(observe(p));
			sinceStep = 0;
		}
	}

	private JsonObject observe(Player p) {
		JsonObject o = Observer.observe(p, inputs);
		if (inputs.contains(NodeType.IN_CHAT)) o.add("chat", ChatFeed.take());
		if (extras != null) {
			JsonObject e = extras.get();
			if (e != null) e.entrySet().forEach(en -> o.add(en.getKey(), en.getValue()));
		}
		o.addProperty("score", Math.round(score * 10) / 10.0);
		synchronized (recent) {
			if (!recent.isEmpty()) {
				JsonArray r = new JsonArray();
				recent.forEach(r::add);
				o.add("points_since_last_step", r);
				recent.clear();
			}
		}
		return o;
	}

	private void act(JsonObject observation) {
		waiting = true;
		steps++;
		JsonObject body = new JsonObject();
		body.addProperty("session", session);
		body.add("observation", observation);
		bridge.post("/v1/act", body, Duration.ofSeconds(60)).whenComplete((resp, err) -> {
			waiting = false;
			if (state != State.RUNNING) return;
			if (err != null) {
				fail(message(err));
				return;
			}
			JsonArray actions = resp.has("actions") && resp.get("actions").isJsonArray() ? resp.getAsJsonArray("actions") : new JsonArray();
			thought = text(resp, "thought");
			String now = text(resp, "skill");
			if (!now.isBlank() && !now.equals(skill)) {
				if (!skill.isBlank()) say.accept("AI: " + now.replace('/', ' ').replace('_', ' ') + " bot now");
				skill = now;
			}
			String line = cleanChat(text(resp, "say"));
			if (!line.isEmpty() && canTalk() && talk != null) talk.accept(line);
			runner.replace(actions, outputs);
			JsonObject step = new JsonObject();
			step.addProperty("step", steps);
			step.addProperty("episode", episode);
			step.add("observation", observation);
			step.add("actions", actions);
			step.addProperty("thought", thought);
			log.write("step", step);
		});
	}

	private static String text(JsonObject o, String key) {
		return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
	}

	/** A chat line the AI may send: plain text, never a command, at most 200 characters. */
	public static String cleanChat(String s) {
		s = s.replaceAll("[\\p{Cntrl}\u00a7]", " ").replaceAll("\\s+", " ").trim();
		while (s.startsWith("/")) s = s.substring(1).trim();
		return s.length() > 200 ? s.substring(0, 200) : s;
	}

	private void sendWatch(JsonArray actions) {
		steps++;
		JsonObject body = new JsonObject();
		body.addProperty("session", session);
		body.add("observation", watchObservation);
		body.add("actions", actions);
		body.addProperty("actor", "human");
		JsonObject step = new JsonObject();
		step.addProperty("step", steps);
		step.addProperty("episode", episode);
		step.add("observation", watchObservation);
		step.add("actions", actions);
		step.addProperty("actor", "human");
		log.write("step", step);
		List<JsonObject> held;
		synchronized (heldRewards) {
			held = new ArrayList<>(heldRewards);
			heldRewards.clear();
		}
		// the rewards of this window go after its step, so the Local AI app links them to it
		bridge.post("/v1/observe", body, Duration.ofSeconds(30)).whenComplete((resp, err) -> {
			if (err != null && state == State.RUNNING) {
				fail(message(err));
				return;
			}
			held.forEach(r -> bridge.post("/v1/reward", r, Duration.ofSeconds(10)));
		});
	}

	private void reward(NodeType event, String detail) {
		Integer points = rewards.get(event);
		if (points == null || points == 0) {
			if (event == NodeType.EV_DIE) episode++;
			return;
		}
		score += points;
		String text = event.label.toLowerCase() + (detail.isBlank() ? "" : " (" + detail + ")");
		JsonObject r = new JsonObject();
		r.addProperty("points", points);
		r.addProperty("event", text);
		synchronized (recent) {
			if (recent.size() < 20) recent.add(r.deepCopy());
		}
		JsonObject entry = r.deepCopy();
		entry.addProperty("key", event.key);
		entry.addProperty("episode", episode);
		entry.addProperty("score", score);
		log.write("reward", entry);
		if (event == NodeType.EV_DIE) episode++;
		say.accept((points > 0 ? "+" : "") + points + " " + text + "  ·  score " + Math.round(score));
		if (state != State.RUNNING || session == null) return;
		r.addProperty("session", session);
		if (mode == Config.Mode.WATCH) {
			synchronized (heldRewards) {
				heldRewards.add(r);
			}
		} else {
			bridge.post("/v1/reward", r, Duration.ofSeconds(10));
		}
	}

	public void stop() {
		State was = state;
		state = State.STOPPED;
		runner.clear();
		if (session != null && was != State.FAILED) {
			JsonObject body = new JsonObject();
			body.addProperty("session", session);
			bridge.post("/v1/end", body, Duration.ofSeconds(5));
		}
		JsonObject end = new JsonObject();
		end.addProperty("score", score);
		end.addProperty("steps", steps);
		log.write("end", end);
		log.close();
	}
}
