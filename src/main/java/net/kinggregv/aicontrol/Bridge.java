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

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/**
 * Talks to the MC OS Local AI app's bridge on this PC. No setup: the bridge listens on
 * 127.0.0.1:11450, and also writes the port it really uses to ~/.local/share/mcos-local-ai/bridge.json.
 * Every call is asynchronous, so the game never waits for the AI.
 */
public final class Bridge {
	public static final int DEFAULT_PORT = 11450;
	private static final Gson GSON = new Gson();
	private static final HttpClient HTTP = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(2))
		.proxy(HttpClient.Builder.NO_PROXY)
		.build();

	private volatile int port = DEFAULT_PORT;

	/** Status of the Local AI app: ready, the model it uses, or why it can't play. */
	public record Status(boolean reachable, boolean ready, String model, String reason) {}

	/** Finds the bridge (fixed port first, then bridge.json) and asks for its status. */
	public CompletableFuture<Status> status() {
		return statusAt(DEFAULT_PORT).thenCompose(s -> {
			if (s.reachable()) {
				port = DEFAULT_PORT;
				return CompletableFuture.completedFuture(s);
			}
			int filePort = portFromFile();
			if (filePort <= 0 || filePort == DEFAULT_PORT) return CompletableFuture.completedFuture(s);
			return statusAt(filePort).thenApply(s2 -> {
				if (s2.reachable()) port = filePort;
				return s2;
			});
		});
	}

	private CompletableFuture<Status> statusAt(int p) {
		HttpRequest req = HttpRequest.newBuilder(uri(p, "/v1/status")).timeout(Duration.ofSeconds(3)).GET().build();
		return HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).handle((resp, err) -> {
			if (err != null || resp.statusCode() != 200) {
				return new Status(false, false, "", "The Local AI app isn't running on this PC. Install or open Local AI first.");
			}
			try {
				JsonObject o = JsonParser.parseString(resp.body()).getAsJsonObject();
				boolean ready = o.has("ready") && o.get("ready").getAsBoolean();
				String model = o.has("model") && !o.get("model").isJsonNull() ? o.get("model").getAsString() : "";
				String reason = o.has("reason") && !o.get("reason").isJsonNull() ? o.get("reason").getAsString() : "";
				return new Status(true, ready, model, reason);
			} catch (RuntimeException e) {
				return new Status(false, false, "", "The Local AI app answered something unexpected.");
			}
		});
	}

	/** Port from the discovery file the Local AI app writes, or -1. */
	static int portFromFile() {
		for (Path file : discoveryFiles()) {
			try {
				if (!Files.isRegularFile(file)) continue;
				JsonObject o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
				if (o.has("port")) return o.get("port").getAsInt();
			} catch (Exception ignored) {
				// try the next place
			}
		}
		return -1;
	}

	private static Path[] discoveryFiles() {
		String home = System.getProperty("user.home");
		String xdg = System.getenv("XDG_DATA_HOME");
		Path data = xdg != null && !xdg.isBlank() ? Path.of(xdg) : Path.of(home, ".local", "share");
		String appData = System.getenv("APPDATA");
		return new Path[] {
			data.resolve("mcos-local-ai").resolve("bridge.json"),
			appData != null ? Path.of(appData, "mcos-local-ai", "bridge.json") : data.resolve("mcos-local-ai").resolve("bridge.json"),
			Path.of(home, "Library", "Application Support", "mcos-local-ai", "bridge.json"),
		};
	}

	public CompletableFuture<JsonObject> post(String path, JsonObject body, Duration timeout) {
		HttpRequest req = HttpRequest.newBuilder(uri(port, path))
			.timeout(timeout)
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body)))
			.build();
		return HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenApply(resp -> {
			if (resp.statusCode() / 100 != 2) {
				// the Local AI app explains itself in {"error": "..."} (no model picked, Ollama not running...)
				String why = errorText(resp.body());
				if (why != null) throw new IllegalStateException(why);
				throw new IllegalStateException("Local AI answered " + resp.statusCode() + ": " + shorten(resp.body()));
			}
			String text = resp.body();
			if (text == null || text.isBlank()) return new JsonObject();
			JsonElement e = JsonParser.parseString(text);
			return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
		});
	}

	/** A short, plain reason for a failed call. */
	public static String message(Throwable t) {
		if (t == null) return "Local AI didn't answer.";
		while (t.getCause() != null && (t.getMessage() == null || t instanceof java.util.concurrent.CompletionException)) t = t.getCause();
		if (t instanceof java.net.ConnectException || t instanceof java.net.http.HttpConnectTimeoutException) {
			return "Local AI isn't running. Open Local AI (Minecraft AI) first.";
		}
		if (t instanceof java.net.http.HttpTimeoutException) return "Local AI didn't answer in time.";
		String m = t.getMessage();
		return m == null || m.isBlank() ? t.getClass().getSimpleName() : m;
	}

	private static String errorText(String body) {
		try {
			JsonElement e = JsonParser.parseString(body);
			if (e.isJsonObject() && e.getAsJsonObject().has("error")) return e.getAsJsonObject().get("error").getAsString();
		} catch (RuntimeException ignored) {
			// not JSON
		}
		return null;
	}

	private static String shorten(String s) {
		if (s == null) return "";
		return s.length() > 200 ? s.substring(0, 200) + "…" : s;
	}

	private static URI uri(int p, String path) {
		return URI.create("http://127.0.0.1:" + p + path);
	}
}
