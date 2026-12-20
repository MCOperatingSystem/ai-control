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
import net.kinggregv.aicontrol.ChatFeed;
import net.kinggregv.aicontrol.Config;
import net.kinggregv.aicontrol.bot.BotDriver;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;

/**
 * AI Control is only a link to the Local AI app: it sends what happens in the game and your keys and mouse, and
 * presses the keys Local AI sends. The AI itself (what it sees, which keys it may press, points, modes) is set up in
 * Local AI's Minecraft AI page. J starts and stops it, K opens Local AI.
 */
public final class AiControlClient implements ClientModInitializer {
	private static final Link LINK = new Link();
	private static volatile BotDriver serverBot;

	@Override
	public void onInitializeClient() {
		Config.load();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("aicontrol", "main"));
		KeyMapping toggle = register(new KeyMapping("key.aicontrol.toggle", InputConstants.KEY_J, category));
		KeyMapping open = register(new KeyMapping("key.aicontrol.open", InputConstants.KEY_K, category));

		ClientTickEvents.START_CLIENT_TICK.register(mc -> {
			while (toggle.consumeClick()) LINK.toggle(mc);
			while (open.consumeClick()) say(mc, LocalAi.open());
			LINK.tick(mc);
			if (!Config.hintShown && mc.player != null && mc.level != null) {
				Config.hintShown = true;
				Config.save();
				Component hint = Component.literal("AI Control: set up the AI in the Local AI app (Minecraft AI, or press K). J starts and stops it.");
				//? if >=26.1 {
				mc.player.sendSystemMessage(hint);
				//?} else {
				/*mc.player.displayClientMessage(hint, false);
				*///?}
			}
		});

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			BotDriver b = serverBot;
			if (b != null) b.tick();
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			BotDriver b = serverBot;
			if (b != null) b.remove();
			serverBot = null;
		});

		// things your own player does, reported as events (Local AI decides the points)
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() && player == Minecraft.getInstance().player) LINK.tracker().onAttack(entity);
			return InteractionResult.PASS;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() && player == Minecraft.getInstance().player && !player.getItemInHand(hand).isEmpty()) {
				boolean replace = level.getBlockState(hit.getBlockPos()).canBeReplaced();
				LINK.tracker().onUseOnBlock(player, replace ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection()));
			}
			return InteractionResult.PASS;
		});
		ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) ->
			LINK.tracker().onBreak(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath()));

		// chat, for Local AI's leader (only while the AI runs)
		ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> {
			if (!"off".equals(LINK.control())) ChatFeed.add(message.getString());
		});
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!"off".equals(LINK.control()) && !overlay) ChatFeed.add(message.getString());
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> dispatcher.register(
			literal("aicontrol").executes(ctx -> {
				say(Minecraft.getInstance(), LocalAi.open());
				return 1;
			}).then(literal("start").executes(ctx -> {
				if ("off".equals(LINK.control())) LINK.toggle(Minecraft.getInstance());
				return 1;
			})).then(literal("stop").executes(ctx -> {
				if (!"off".equals(LINK.control())) LINK.toggle(Minecraft.getInstance());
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

	/** Server thread: the bot to move. */
	static void setBot(BotDriver b) {
		serverBot = b;
	}

	static void clearBot(BotDriver b) {
		if (serverBot == b) serverBot = null;
	}

	static void say(Minecraft mc, String text) {
		if (mc.player == null || text == null || text.isBlank()) return;
		//? if >=26.1 {
		mc.player.sendOverlayMessage(Component.literal(text));
		//?} else {
		/*mc.player.displayClientMessage(Component.literal(text), true);
		*///?}
	}
}
