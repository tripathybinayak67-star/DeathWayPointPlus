package io.github.deathwaypointplus.tracker;

import io.github.deathwaypointplus.config.ModConfig;
import io.github.deathwaypointplus.data.DeathRecord;
import io.github.deathwaypointplus.data.DeathStore;
import io.github.deathwaypointplus.data.ItemSnapshot;
import io.github.deathwaypointplus.data.LootAnalyzer;
import io.github.deathwaypointplus.data.PortalMath;
import io.github.deathwaypointplus.data.Vec3Record;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

public final class DeathTracker {
	private static final int BLACK_BOX_SAMPLES = 20;
	private static final double ITEM_LOADED_RADIUS = 128.0;

	private static final DeathTracker INSTANCE = new DeathTracker();

	private final Deque<Vec3Record> blackBoxBuffer = new ArrayDeque<>(BLACK_BOX_SAMPLES + 2);
	private List<ItemSnapshot> lastLiveInventory = List.of();
	private int lastLiveXp = 0;
	private Vec3Record lastSafePos;

	private boolean recordedCurrentDeath = false;
	private boolean portalTargetPinned = false;
	private int tickCounter = 0;
	private int sonarCooldown = 0;
	private int cursedZoneCount = 0;
	private long lastSaveTick = 0;

	private DeathTracker() {
	}

	public static DeathTracker get() {
		return INSTANCE;
	}

	public void onWorldJoin(Minecraft client) {
		String key = resolveWorldKey(client);
		DeathStore.get().loadWorld(key);
		blackBoxBuffer.clear();
		lastLiveInventory = List.of();
		lastSafePos = null;
		recordedCurrentDeath = false;
		portalTargetPinned = false;
		cursedZoneCount = 0;
	}

	public void onWorldDisconnect() {
		DeathStore.get().save();
		blackBoxBuffer.clear();
		lastLiveInventory = List.of();
		lastSafePos = null;
		recordedCurrentDeath = false;
	}

	public void onDeathScreenOpen(Component causeComponent, LocalPlayer player) {
		if (recordedCurrentDeath || player == null) {
			return;
		}
		recordDeath(player, causeComponent != null ? causeComponent.getString() : "Died");
	}

	public void onClientTick(Minecraft client) {
		LocalPlayer player = client.player;
		Level level = client.level;
		if (player == null || level == null) {
			return;
		}

		tickCounter++;
		if (player.isAlive() && player.getHealth() > 0.0f) {
			recordedCurrentDeath = false;
			sampleLiveState(player, level);
		} else if (!recordedCurrentDeath) {
			recordDeath(player, player.getName().getString() + " died");
		}

		ModConfig cfg = ModConfig.get();
		String dim = level.dimension().identifier().toString();
		Optional<DeathRecord> activeOpt = DeathStore.get().getActiveWaypoint();

		if (activeOpt.isPresent()) {
			DeathRecord active = activeOpt.get();
			boolean sameDim = dim.equals(active.dimension);

			if (cfg.despawnTimerEnabled && !active.recovered && !active.isDespawnExpired()) {
				boolean shouldTick = !cfg.pauseDespawnWhenUnloaded
						|| (sameDim && active.horizontalDistanceTo(player.getX(), player.getZ()) <= ITEM_LOADED_RADIUS);
				if (shouldTick) {
					active.despawnElapsedSeconds = Math.min(300.0, active.despawnElapsedSeconds + 0.05);
					if (tickCounter - lastSaveTick >= 100) {
						DeathStore.get().save();
						lastSaveTick = tickCounter;
					}
				}
			}

			if (sameDim && player.isAlive()) {
				double dist = active.distanceTo(player.getX(), player.getY(), player.getZ());
				if (!active.recovered && dist <= cfg.arrivalRadius) {
					DeathStore.get().markRecovered(active.id);
					long dur = active.recoveryDurationSeconds();
					String timeNote = dur >= 0 ? " in " + formatDuration(dur) : "";
					player.sendOverlayMessage(
							Component.literal("[DWP] Reached Death #" + active.id + timeNote + " - marked recovered.")
									.withStyle(ChatFormatting.GREEN)
					);
					player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.65f, 1.25f);
				} else {
					if (cfg.breadcrumbTrailEnabled && tickCounter % 4 == 0) {
						spawnBreadcrumbParticles(player, level, active.x, active.y, active.z);
					}
					if (cfg.audioSonarEnabled) {
						tickSonar(player, active.x, active.y, active.z, cfg.sonarVolume);
					}
				}
			} else if (portalTargetPinned && player.isAlive()) {
				PortalMath.convertForDimension(active, dim).ifPresent(target -> {
					if (cfg.breadcrumbTrailEnabled && tickCounter % 4 == 0) {
						spawnBreadcrumbParticles(player, level, target.x(), target.y(), target.z());
					}
				});
			}
		}

		if (cfg.cursedZoneAlerts && tickCounter % 20 == 0) {
			cursedZoneCount = DeathStore.get().countNearbyDeaths(
					dim, player.getX(), player.getY(), player.getZ(), cfg.cursedZoneRadius);
		} else if (!cfg.cursedZoneAlerts) {
			cursedZoneCount = 0;
		}
	}

	private void sampleLiveState(LocalPlayer player, Level level) {
		if (tickCounter % 5 == 0) {
			List<ItemSnapshot> snap = LootAnalyzer.captureInventory(player);
			if (!snap.isEmpty() || lastLiveInventory.isEmpty()) {
				lastLiveInventory = snap;
			}
			lastLiveXp = player.experienceLevel;
		}

		if (tickCounter % 10 == 0) {
			Vec3Record pos = new Vec3Record(player.getX(), player.getY(), player.getZ());
			if (blackBoxBuffer.size() >= BLACK_BOX_SAMPLES) {
				blackBoxBuffer.removeFirst();
			}
			blackBoxBuffer.addLast(pos);

			if (player.onGround() && !player.isInLava() && !player.isOnFire() && player.getY() > level.getMinY() + 2) {
				BlockPos below = player.blockPosition().below();
				BlockState belowState = level.getBlockState(below);
				if (belowState.isSolid()) {
					lastSafePos = pos;
				}
			}
		}
	}

	private void recordDeath(LocalPlayer player, String cause) {
		recordedCurrentDeath = true;
		Level level = player.level();
		long now = System.currentTimeMillis();

		List<ItemSnapshot> directSnap = LootAnalyzer.captureInventory(player);
		List<ItemSnapshot> lostItems = directSnap.isEmpty() ? new ArrayList<>(lastLiveInventory) : directSnap;
		int xp = player.experienceLevel > 0 ? player.experienceLevel : lastLiveXp;

		DeathRecord rec = new DeathRecord();
		rec.epochMillis = now;
		rec.timestamp = DeathRecord.formatTimestamp(now);
		rec.x = player.getX();
		rec.y = player.getY();
		rec.z = player.getZ();
		rec.dimension = level.dimension().identifier().toString();
		rec.biome = resolveBiome(level, player.blockPosition());
		rec.weather = level.isThundering() ? "Thunderstorm" : (level.isRaining() ? "Rain" : "Clear");
		rec.dayTime = level.getOverworldClockTime() % 24000L;
		rec.cause = cause == null || cause.isBlank() ? "Unknown cause" : cause;
		rec.hazardLevel = LootAnalyzer.classifyHazard(rec.cause);
		rec.xpLevel = xp;
		rec.lostItems = lostItems;
		rec.lootScore = LootAnalyzer.totalLootScore(lostItems, xp);
		rec.recoveryTip = LootAnalyzer.suggestCorpseRunTip(rec.cause, rec.dimension, rec.hazardLevel);
		rec.lastSafePos = lastSafePos;
		rec.blackBoxPath = new ArrayList<>(blackBoxBuffer);
		rec.blackBoxPath.add(new Vec3Record(rec.x, rec.y, rec.z));

		DeathRecord saved = DeathStore.get().addDeath(rec);
		portalTargetPinned = false;

		if (ModConfig.get().chatSummaryOnDeath) {
			String tier = LootAnalyzer.lootTierLabel(saved.lootScore);
			String msg = String.format(
					"[DWP] Death #%d saved at %s (%s) | %d stacks (%s loot) | %s",
					saved.id, saved.coordsString(), saved.shortDimension(),
					saved.lostItems.size(), tier, saved.cause
			);
			player.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.AQUA));
		}
	}

	private void spawnBreadcrumbParticles(LocalPlayer player, Level level, double tx, double ty, double tz) {
		Vec3 from = player.position();
		Vec3 to = new Vec3(tx, ty, tz);
		Vec3 delta = to.subtract(from);
		double totalDist = delta.length();
		if (totalDist < 3.0) {
			return;
		}
		Vec3 dir = delta.normalize();
		int steps = (int) Math.min(8, totalDist / 2.2);
		for (int i = 1; i <= steps; i++) {
			double stepDist = i * 2.2 + ((tickCounter % 12) * 0.12);
			if (stepDist >= totalDist) {
				break;
			}
			Vec3 pt = from.add(dir.scale(stepDist));
			level.addParticle(ParticleTypes.END_ROD, pt.x, pt.y + 0.35, pt.z, 0.0, 0.015, 0.0);
		}
	}

	private void tickSonar(LocalPlayer player, double tx, double ty, double tz, float volume) {
		if (sonarCooldown > 0) {
			sonarCooldown--;
			return;
		}
		double dist = Math.sqrt(
				Math.pow(tx - player.getX(), 2)
						+ Math.pow(ty - player.getY(), 2)
						+ Math.pow(tz - player.getZ(), 2)
		);
		int interval = (int) Math.max(8, Math.min(44, dist * 0.45));
		sonarCooldown = interval;

		Vec3 look = player.getLookAngle().normalize();
		Vec3 toTarget = new Vec3(tx - player.getX(), ty - player.getY(), tz - player.getZ()).normalize();
		double alignment = Math.max(-1.0, Math.min(1.0, look.dot(toTarget)));
		float pitch = (float) Math.max(0.6, Math.min(1.95, 0.85 + alignment * 0.45 + (1.0 - Math.min(1.0, dist / 150.0)) * 0.55));
		player.playSound(SoundEvents.NOTE_BLOCK_BELL.value(), volume, pitch);
	}

	public int getCursedZoneCount() {
		return cursedZoneCount;
	}

	public boolean isPortalTargetPinned() {
		return portalTargetPinned;
	}

	public boolean togglePortalTargetPinned() {
		portalTargetPinned = !portalTargetPinned;
		return portalTargetPinned;
	}

	private static String resolveBiome(Level level, BlockPos pos) {
		try {
			return level.getBiome(pos).unwrapKey()
					.map(key -> key.identifier().getPath().replace('_', ' '))
					.orElse("unknown");
		} catch (Exception e) {
			return "unknown";
		}
	}

	private static String resolveWorldKey(Minecraft client) {
		if (client.hasSingleplayerServer() && client.getSingleplayerServer() != null) {
			return "sp_" + client.getSingleplayerServer().getWorldData().getLevelName();
		}
		ServerData server = client.getCurrentServer();
		if (server != null && server.ip != null && !server.ip.isBlank()) {
			return "mp_" + server.ip;
		}
		return "local_world";
	}

	public static String formatDuration(long totalSeconds) {
		if (totalSeconds < 0) {
			return "--";
		}
		long h = totalSeconds / 3600;
		long m = (totalSeconds % 3600) / 60;
		long s = totalSeconds % 60;
		if (h > 0) {
			return String.format("%dh %02dm", h, m);
		}
		if (m > 0) {
			return String.format("%dm %02ds", m, s);
		}
		return s + "s";
	}
}
