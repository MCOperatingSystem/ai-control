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

//? if >=26.1 {
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;
//?} else {
/*import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;
*///?}

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Set;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
//? if >=26.1 {
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
//?} else {
/*import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
*///?}
import net.kinggregv.aicontrol.Agent;
import net.kinggregv.aicontrol.Config;
import net.kinggregv.aicontrol.ChatFeed;
import net.kinggregv.aicontrol.bot.BotDriver;
import net.kinggregv.aicontrol.client.gui.NodeEditorScreen;
import net.kinggregv.aicontrol.graph.NodeType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;

public final class AiControlClient implements ClientModInitializer {
	private static Agent agent;
	private static volatile BotDriver bot;
	private static Set<NodeType> inputs = Set.of();
	private static final TakeOver TAKE_OVER = new TakeOver();
	private static final Watcher WATCHER = new Watcher();
	private static final Senses SENSES = new Senses();
	private static boolean openEditor;

	@Override
	public void onInitializeClient() {
		Config.load();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("aicontrol", "main"));
		KeyMapping toggle = register(new KeyMapping("key.aicontrol.toggle", InputConstants.KEY_J, category));
		KeyMapping editor = register(new KeyMapping("key.aicontrol.editor", InputConstants.KEY_K, category));

		ClientTickEvents.START_CLIENT_TICK.register(mc -> {
			while (toggle.consumeClick()) toggle(mc);
			while (editor.consumeClick()) openEditor = true;
			if (openEditor && mc.player != null) {
				openEditor = false;
				Compat.setScreen(mc, new NodeEditorScreen(Compat.screen(mc)));
			}
			tickClient(mc);
			if (!Config.hintShown && mc.player != null && mc.level != null) {
				Config.hintShown = true;
				Config.save();
				Component hint = Component.literal("AI Control: press K to set up the AI, J to start or stop it.");
				//? if >=26.1 {
				mc.player.sendSystemMessage(hint);
				//?} else {
				/*mc.player.displayClientMessage(hint, false);
				*///?}
			}
		});

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			BotDriver b = bot;
			if (b != null) b.tick();
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			BotDriver b = bot;
			if (b != null) b.remove();
			bot = null;
		});

		// things your own player does, for the rewards (take over and watch modes)
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() && agent != null && agent.mode != Config.Mode.BOT && player == Minecraft.getInstance().player) {
				agent.tracker.onAttack(entity);
			}
			return InteractionResult.PASS;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() && agent != null && agent.mode != Config.Mode.BOT && player == Minecraft.getInstance().player
				&& !player.getItemInHand(hand).isEmpty()) {
				boolean replace = level.getBlockState(hit.getBlockPos()).canBeReplaced();
				agent.tracker.onUseOnBlock(player, replace ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection()));
			}
			return InteractionResult.PASS;
		});
		ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> {
			if (agent != null && agent.mode != Config.Mode.BOT) {
				agent.tracker.onBreak(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath());
			}
		});

		// chat for Local AI's leader (only while the AI runs)
		ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> {
			if (agent != null) ChatFeed.add(message.getString());
		});
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (agent != null && !overlay) ChatFeed.add(message.getString());
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> dispatcher.register(
			literal("aicontrol").executes(ctx -> {
				openEditor = true;
				return 1;
			}).then(literal("start").executes(ctx -> {
				if (agent == null) toggle(Minecraft.getInstance());
				return 1;
			})).then(literal("stop").executes(ctx -> {
				stop(Minecraft.getInstance());
				return 1;
			}))));
	}

	private static KeyMapping register(KeyMapping mapping) {
		//? if >=26.1 {
		return KeyMappingHelper.registerKeyMapping(mapping);
		//?} else {
		/*return KeyBindingHelper.registerKeyBinding(mapping);
		*///?}
	}

	public static boolean running() {
		return agent != null;
	}

	public static Agent agent() {
		return agent;
	}

	public static void toggle(Minecraft mc) {
		if (agent != null) {
			stop(mc);
			return;
		}
		if (mc.player == null) return;
		Config.Mode mode = Config.mode;
		IntegratedServer server = mc.getSingleplayerServer();
		if (mode == Config.Mode.BOT && server == null) {
			say(mc, "A bot player needs a world you host (singleplayer or Open to LAN).");
			return;
		}
		if (Config.graph.outputs().stream().allMatch(t -> t == NodeType.OUT_CHAT) && mode != Config.Mode.WATCH) {
			say(mc, "The AI has nothing it may do: press K and wire the Local AI node to at least one output.");
			return;
		}
		if (Config.graph.rewards().isEmpty()) {
			say(mc, "No point nodes are wired, so the AI can't learn: press K and wire some into Score.");
			return;
		}
		inputs = Config.graph.inputs();
		Agent a = new Agent(mode, Config.graph, text -> mc.execute(() -> say(mc, text)));
		if (mode != Config.Mode.BOT) {
			a.extras = () -> SENSES.extras(inputs);
			SENSES.start(mc, inputs);
		}
		if (mode == Config.Mode.WATCH) {
			WATCHER.take(); // start from a clean slate
			a.humanActions = WATCHER::take;
		}
		ChatFeed.take(); // only what's said from now on
		if (mode == Config.Mode.TAKE_OVER) {
			a.talk = line -> mc.execute(() -> {
				if (mc.player != null && agent == a) mc.player.connection.sendChat(line);
			});
		}
		agent = a;
		if (mode == Config.Mode.BOT) {
			BotDriver driver = new BotDriver(server, mc.player.getUUID(), Config.botName, a);
			a.talk = line -> server.execute(() -> driver.chat(line));
			server.execute(() -> bot = driver);
		}
		say(mc, "Connecting to Local AI…");
	}

	public static void stop(Minecraft mc) {
		stop(mc, true);
	}

	private static void stop(Minecraft mc, boolean announce) {
		Agent a = agent;
		if (a == null) return;
		agent = null;
		a.stop();
		TAKE_OVER.release(mc);
		SENSES.stop(mc);
		BotDriver b = bot;
		IntegratedServer server = mc.getSingleplayerServer();
		if (b != null && server != null) {
			server.execute(() -> {
				b.remove();
				if (bot == b) bot = null;
			});
		} else {
			bot = null;
		}
		if (announce) say(mc, "AI stopped. Score: " + Math.round(a.score()));
	}

	private static void tickClient(Minecraft mc) {
		Agent a = agent;
		if (a == null) return;
		if (mc.player == null || mc.level == null) {
			stop(mc);
			return;
		}
		if (a.state() == Agent.State.FAILED) {
			stop(mc, false); // the reason is already on screen
			return;
		}
		if (a.mode == Config.Mode.BOT) return; // the bot runs on the server thread
		if (Compat.screen(mc) != null) {
			// menus open: the AI waits (and lets go of the keys)
			TAKE_OVER.release(mc);
			return;
		}
		SENSES.tick(mc, inputs);
		if (a.mode == Config.Mode.WATCH) {
			WATCHER.tick(mc, mc.player);
			a.tick(mc.player);
		} else {
			a.tick(mc.player);
			TAKE_OVER.apply(mc, mc.player, a.runner.tick());
		}
	}

	static void say(Minecraft mc, String text) {
		if (mc.player == null) return;
		//? if >=26.1 {
		mc.player.sendOverlayMessage(Component.literal(text));
		//?} else {
		/*mc.player.displayClientMessage(Component.literal(text), true);
		*///?}
	}
}
