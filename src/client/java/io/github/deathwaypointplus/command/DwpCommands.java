package io.github.deathwaypointplus.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.deathwaypointplus.config.ModConfig;
import io.github.deathwaypointplus.data.DeathRecord;
import io.github.deathwaypointplus.data.DeathStore;
import io.github.deathwaypointplus.data.LootAnalyzer;
import io.github.deathwaypointplus.data.PortalMath;
import io.github.deathwaypointplus.gui.DeathLedgerScreen;
import io.github.deathwaypointplus.tracker.DeathTracker;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public final class DwpCommands {
	private DwpCommands() {
	}

	public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		dispatcher.register(ClientCommands.literal("dwp")
				.executes(ctx -> {
					openGui();
					return 1;
				})
				.then(ClientCommands.literal("gui").executes(ctx -> {
					openGui();
					return 1;
				}))
				.then(ClientCommands.literal("list").executes(ctx -> {
					List<DeathRecord> list = DeathStore.get().getDeaths();
					if (list.isEmpty()) {
						send(ctx.getSource(), "No deaths recorded in this world yet.", ChatFormatting.GRAY);
						return 1;
					}
					send(ctx.getSource(), "Recent Deaths (showing up to 8):", ChatFormatting.AQUA);
					int max = Math.min(8, list.size());
					for (int i = 0; i < max; i++) {
						DeathRecord r = list.get(i);
						String status = r.recovered ? "[REC]" : "[OPEN]";
						send(ctx.getSource(),
								String.format("#%d %s %s (%s) - %s [%d stacks]",
										r.id, status, r.coordsString(), r.shortDimension(), r.cause, r.lostItems.size()),
								r.recovered ? ChatFormatting.GREEN : ChatFormatting.WHITE);
					}
					return 1;
				}))
				.then(ClientCommands.literal("toggle").executes(ctx -> toggleBeam(ctx.getSource())))
				.then(ClientCommands.literal("beam").executes(ctx -> toggleBeam(ctx.getSource())))
				.then(ClientCommands.literal("multibeam").executes(ctx -> {
					ModConfig cfg = ModConfig.get();
					cfg.multiBeamMode = !cfg.multiBeamMode;
					cfg.save();
					send(ctx.getSource(), "Multi-Beam mode: " + onOff(cfg.multiBeamMode), ChatFormatting.AQUA);
					return 1;
				}))
				.then(ClientCommands.literal("hud").executes(ctx -> {
					ModConfig cfg = ModConfig.get();
					cfg.compassHudEnabled = !cfg.compassHudEnabled;
					cfg.save();
					send(ctx.getSource(), "Compass HUD: " + onOff(cfg.compassHudEnabled), ChatFormatting.AQUA);
					return 1;
				}))
				.then(ClientCommands.literal("trail").executes(ctx -> {
					ModConfig cfg = ModConfig.get();
					cfg.breadcrumbTrailEnabled = !cfg.breadcrumbTrailEnabled;
					cfg.save();
					send(ctx.getSource(), "Breadcrumb Trail: " + onOff(cfg.breadcrumbTrailEnabled), ChatFormatting.AQUA);
					return 1;
				}))
				.then(ClientCommands.literal("sonar").executes(ctx -> {
					ModConfig cfg = ModConfig.get();
					cfg.audioSonarEnabled = !cfg.audioSonarEnabled;
					cfg.save();
					send(ctx.getSource(), "Audio Sonar: " + onOff(cfg.audioSonarEnabled), ChatFormatting.AQUA);
					return 1;
				}))
				.then(ClientCommands.literal("blackbox").executes(ctx -> {
					ModConfig cfg = ModConfig.get();
					cfg.showBlackBoxTrail = !cfg.showBlackBoxTrail;
					cfg.save();
					send(ctx.getSource(), "Black-Box 10s Death Trail: " + onOff(cfg.showBlackBoxTrail), ChatFormatting.AQUA);
					return 1;
				}))
				.then(ClientCommands.literal("safeanchor").executes(ctx -> {
					ModConfig cfg = ModConfig.get();
					cfg.showSafeAnchor = !cfg.showSafeAnchor;
					cfg.save();
					send(ctx.getSource(), "Last Safe Ground Anchor: " + onOff(cfg.showSafeAnchor), ChatFormatting.AQUA);
					return 1;
				}))
				.then(ClientCommands.literal("clear").executes(ctx -> {
					DeathStore.get().clearActiveBeam();
					send(ctx.getSource(), "Cleared active death beam.", ChatFormatting.YELLOW);
					return 1;
				}))
				.then(ClientCommands.literal("pin")
						.then(ClientCommands.argument("id", IntegerArgumentType.integer(1))
								.executes(ctx -> {
									int id = IntegerArgumentType.getInteger(ctx, "id");
									Optional<DeathRecord> found = DeathStore.get().getById(id);
									if (found.isEmpty()) {
										send(ctx.getSource(), "Death #" + id + " not found.", ChatFormatting.RED);
										return 0;
									}
									DeathStore.get().pinDeath(id);
									ModConfig cfg = ModConfig.get();
									cfg.beamEnabled = true;
									cfg.save();
									send(ctx.getSource(), "Pinned beam to Death #" + id + " at " + found.get().coordsString(), ChatFormatting.GREEN);
									return 1;
								})))
				.then(ClientCommands.literal("portal").executes(ctx -> {
					boolean pinned = DeathTracker.get().togglePortalTargetPinned();
					Optional<DeathRecord> active = DeathStore.get().getActiveWaypoint();
					if (active.isPresent() && ctx.getSource().getLevel() != null) {
						String dim = ctx.getSource().getLevel().dimension().identifier().toString();
						Optional<PortalMath.PortalTarget> target = PortalMath.convertForDimension(active.get(), dim);
						if (target.isPresent()) {
							send(ctx.getSource(),
									"Portal Link Beam " + onOff(pinned) + " -> " + target.get().coordsString(),
									ChatFormatting.LIGHT_PURPLE);
							return 1;
						}
					}
					send(ctx.getSource(), "Portal Link Beam " + onOff(pinned) + " (activates when in opposite Overworld/Nether dimension).", ChatFormatting.LIGHT_PURPLE);
					return 1;
				}))
				.then(ClientCommands.literal("share")
						.executes(ctx -> shareDeath(ctx.getSource(), -1))
						.then(ClientCommands.argument("id", IntegerArgumentType.integer(1))
								.executes(ctx -> shareDeath(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "id")))))
				.then(ClientCommands.literal("note")
						.then(ClientCommands.argument("id", IntegerArgumentType.integer(1))
								.then(ClientCommands.argument("text", StringArgumentType.greedyString())
										.executes(ctx -> {
											int id = IntegerArgumentType.getInteger(ctx, "id");
											String note = StringArgumentType.getString(ctx, "text");
											if (DeathStore.get().getById(id).isEmpty()) {
												send(ctx.getSource(), "Death #" + id + " not found.", ChatFormatting.RED);
												return 0;
											}
											DeathStore.get().setNote(id, note);
											send(ctx.getSource(), "Updated note on Death #" + id + ".", ChatFormatting.GREEN);
											return 1;
										}))))
				.then(ClientCommands.literal("export")
						.then(ClientCommands.literal("md").executes(ctx -> doExport(ctx.getSource(), true)))
						.then(ClientCommands.literal("csv").executes(ctx -> doExport(ctx.getSource(), false))))
				.then(ClientCommands.literal("stats").executes(ctx -> {
					DeathStore.DeathStats s = DeathStore.get().computeStats();
					send(ctx.getSource(),
							String.format("Deaths: %d (%d recovered) | Streak: %s (Best: %s) | Avg Recovery: %s",
									s.totalDeaths(), s.recoveredCount(),
									DeathTracker.formatDuration(s.currentStreakSeconds()),
									DeathTracker.formatDuration(s.longestStreakSeconds()),
									DeathTracker.formatDuration(s.avgRecoverySeconds())),
							ChatFormatting.AQUA);
					send(ctx.getSource(),
							String.format("Deadliest Cause: %s | Dim: %s | Y-Band: %s | Cursed Zones: %d",
									s.deadliestCause(), s.deadliestDimension(), s.deadliestYBand(), s.cursedZoneCount()),
							ChatFormatting.GRAY);
					return 1;
				}))
		);
	}

	private static int toggleBeam(FabricClientCommandSource source) {
		ModConfig cfg = ModConfig.get();
		cfg.beamEnabled = !cfg.beamEnabled;
		cfg.save();
		send(source, "Death Beam: " + onOff(cfg.beamEnabled), ChatFormatting.AQUA);
		return 1;
	}

	private static int shareDeath(FabricClientCommandSource source, int id) {
		Optional<DeathRecord> recOpt = id > 0 ? DeathStore.get().getById(id) : DeathStore.get().getActiveWaypoint();
		if (recOpt.isEmpty()) {
			send(source, "No death record available to share.", ChatFormatting.RED);
			return 0;
		}
		DeathRecord r = recOpt.get();
		String line = String.format("Death #%d at %s (%s) - %s [%d stacks, %s loot]",
				r.id, r.coordsString(), r.shortDimension(), r.cause, r.lostItems.size(), LootAnalyzer.lootTierLabel(r.lootScore));
		Minecraft client = Minecraft.getInstance();
		if (client.player != null && client.player.connection != null) {
			client.player.connection.sendChat(line);
		}
		return 1;
	}

	private static int doExport(FabricClientCommandSource source, boolean markdown) {
		try {
			Path p = markdown ? DeathStore.get().exportMarkdown() : DeathStore.get().exportCsv();
			send(source, "Exported death ledger to " + p.getFileName(), ChatFormatting.GREEN);
			return 1;
		} catch (Exception e) {
			send(source, "Export failed: " + e.getMessage(), ChatFormatting.RED);
			return 0;
		}
	}

	private static void openGui() {
		Minecraft client = Minecraft.getInstance();
		client.execute(() -> client.setScreenAndShow(new DeathLedgerScreen()));
	}

	private static void send(FabricClientCommandSource source, String text, ChatFormatting color) {
		source.sendFeedback(Component.literal("[DWP] " + text).withStyle(color));
	}

	private static String onOff(boolean v) {
		return v ? "ON" : "OFF";
	}
}
