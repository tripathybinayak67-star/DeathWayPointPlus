package io.github.deathwaypointplus;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.deathwaypointplus.command.DwpCommands;
import io.github.deathwaypointplus.config.ModConfig;
import io.github.deathwaypointplus.gui.DeathLedgerScreen;
import io.github.deathwaypointplus.render.BeamRenderer;
import io.github.deathwaypointplus.render.CompassHud;
import io.github.deathwaypointplus.tracker.DeathTracker;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class DeathWaypointPlusClient implements ClientModInitializer {
	public static final String MOD_ID = "deathwaypointplus";

	private static KeyMapping openLedgerKey;
	private static KeyMapping toggleBeamKey;
	private static KeyMapping toggleHudKey;
	private static KeyMapping toggleHelpersKey;

	@Override
	public void onInitializeClient() {
		ModConfig.get();

		KeyMapping.Category category = KeyMapping.Category.register(
				Identifier.fromNamespaceAndPath(MOD_ID, "main")
		);

		openLedgerKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.deathwaypointplus.open_ledger", InputConstants.KEY_K, category),
				KeyMappingContext.IN_GAME
		);
		toggleBeamKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.deathwaypointplus.toggle_beam", InputConstants.KEY_B, category),
				KeyMappingContext.IN_GAME
		);
		toggleHudKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.deathwaypointplus.toggle_hud", InputConstants.KEY_H, category),
				KeyMappingContext.IN_GAME
		);
		toggleHelpersKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.deathwaypointplus.toggle_helpers", InputConstants.KEY_N, category),
				KeyMappingContext.IN_GAME
		);

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
				client.execute(() -> DeathTracker.get().onWorldJoin(client)));

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
				client.execute(() -> DeathTracker.get().onWorldDisconnect()));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			handleKeybinds(client);
			DeathTracker.get().onClientTick(client);
		});

		LevelRenderEvents.COLLECT_SUBMITS.register(BeamRenderer::onCollectSubmits);

		HudElementRegistry.addLast(
				Identifier.fromNamespaceAndPath(MOD_ID, "compass_hud"),
				CompassHud::extract
		);

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				DwpCommands.register(dispatcher));
	}

	private static void handleKeybinds(Minecraft client) {
		if (client.player == null) {
			return;
		}
		while (openLedgerKey.consumeClick()) {
			client.setScreenAndShow(new DeathLedgerScreen());
		}
		while (toggleBeamKey.consumeClick()) {
			ModConfig cfg = ModConfig.get();
			cfg.beamEnabled = !cfg.beamEnabled;
			cfg.save();
			client.player.sendOverlayMessage(
					Component.literal("[DWP] Death Beam: " + (cfg.beamEnabled ? "ON" : "OFF"))
							.withStyle(ChatFormatting.AQUA)
			);
		}
		while (toggleHudKey.consumeClick()) {
			ModConfig cfg = ModConfig.get();
			cfg.compassHudEnabled = !cfg.compassHudEnabled;
			cfg.save();
			client.player.sendOverlayMessage(
					Component.literal("[DWP] Compass HUD: " + (cfg.compassHudEnabled ? "ON" : "OFF"))
							.withStyle(ChatFormatting.AQUA)
			);
		}
		while (toggleHelpersKey.consumeClick()) {
			ModConfig cfg = ModConfig.get();
			boolean next = !(cfg.breadcrumbTrailEnabled || cfg.audioSonarEnabled);
			cfg.breadcrumbTrailEnabled = next;
			cfg.audioSonarEnabled = next;
			cfg.save();
			client.player.sendOverlayMessage(
					Component.literal("[DWP] Breadcrumb Trail & Audio Sonar: " + (next ? "ON" : "OFF"))
							.withStyle(ChatFormatting.AQUA)
			);
		}
	}
}
