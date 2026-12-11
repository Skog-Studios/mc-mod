package com.example.skogliv_market.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SkoglivMarketClient implements ClientModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger(SkoglivMarketClient.class);
	private static final AhSessionLogger SESSION_LOGGER = new AhSessionLogger();

	public static AhSessionLogger getSessionLogger() {
		return SESSION_LOGGER;
	}

	@Override
	public void onInitializeClient() {
		LOGGER.info("Starting skogliv-market...");

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> SESSION_LOGGER.onServerJoin(client));

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> SESSION_LOGGER.stop());

		ClientTickEvents.END_CLIENT_TICK.register(SESSION_LOGGER::tick);

		net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			SESSION_LOGGER.setCurrentScreen(screen);
			net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.remove(screen).register(SESSION_LOGGER::clearCurrentScreen);
		});

		ClientSendMessageEvents.COMMAND.register(command -> {
			String trimmed = command.trim();
			if (Utils.isSkogliv(Minecraft.getInstance()) && trimmed.equals("ah")) {
				SESSION_LOGGER.capture();
			}
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
			dispatcher.register(
					ClientCommands.literal("sm")
							.then(ClientCommands.literal("meny").executes(context -> {
								boolean active = SESSION_LOGGER.isActive();

								Component message = Component.empty()
										.append(Component.literal("[Skogliv Market] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
										.append(Component.literal("Status: ").withStyle(ChatFormatting.GRAY))
										.append(active
												? Component.literal("AKTIV").withStyle(ChatFormatting.GREEN)
												: Component.literal("DEAKTIVERT").withStyle(ChatFormatting.RED)
										);

								context.getSource().sendFeedback(message);

								return 1;
							}))
							.then(ClientCommands.literal("deaktiver").executes(context -> {
								if (SESSION_LOGGER.isActive()) {
									SESSION_LOGGER.stop();
								}

								Component message = Component.empty()
										.append(Component.literal("[Skogliv Market] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
										.append(Component.literal("Endret status til inaktiv ").withStyle(ChatFormatting.GRAY))
										.append(SESSION_LOGGER.isActive()
												? Component.literal("(AKTIV)").withStyle(ChatFormatting.GREEN)
												: Component.literal("(DEAKTIVERT)").withStyle(ChatFormatting.RED)
										);

								context.getSource().sendFeedback(message);

								return 1;
							}))
							.then(ClientCommands.literal("aktiver").executes(context -> {
								if (!SESSION_LOGGER.isActive()) {
									SESSION_LOGGER.start();
								}

								Component message = Component.empty()
										.append(Component.literal("[Skogliv Market] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
										.append(Component.literal("Endret status til aktiv ").withStyle(ChatFormatting.GRAY))
										.append(SESSION_LOGGER.isActive()
												? Component.literal("(AKTIV)").withStyle(ChatFormatting.GREEN)
												: Component.literal("(DEAKTIVERT)").withStyle(ChatFormatting.RED)
										);

								context.getSource().sendFeedback(message);

								return 1;
							}))
			);
		});
	}
}