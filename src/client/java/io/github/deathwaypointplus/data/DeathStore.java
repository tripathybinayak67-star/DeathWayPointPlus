package io.github.deathwaypointplus.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import io.github.deathwaypointplus.config.ModConfig;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class DeathStore {
	public record DeathStats(
			int totalDeaths,
			int recoveredCount,
			long currentStreakSeconds,
			long longestStreakSeconds,
			long avgRecoverySeconds,
			String deadliestCause,
			String deadliestDimension,
			String deadliestYBand,
			int cursedZoneCount
	) {
	}

	private static final class WorldLedger {
		int nextId = 1;
		int pinnedDeathId = -1;
		boolean beamHiddenForLatest = false;
		long firstJoinedMillis = System.currentTimeMillis();
		long longestStreakSeconds = 0;
		List<DeathRecord> deaths = new ArrayList<>();
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path ROOT_DIR = FabricLoader.getInstance()
			.getConfigDir()
			.resolve("deathwaypointplus");
	private static final Path WORLDS_DIR = ROOT_DIR.resolve("worlds");
	private static final Path EXPORTS_DIR = ROOT_DIR.resolve("exports");
	private static final DateTimeFormatter FILE_FMT = DateTimeFormatter
			.ofPattern("yyyyMMdd_HHmmss")
			.withZone(ZoneId.systemDefault());

	private static final DeathStore INSTANCE = new DeathStore();

	private String activeWorldKey = "default";
	private WorldLedger ledger = new WorldLedger();

	private DeathStore() {
	}

	public static DeathStore get() {
		return INSTANCE;
	}

	public synchronized void loadWorld(String rawWorldKey) {
		String safeKey = sanitizeKey(rawWorldKey);
		this.activeWorldKey = safeKey;
		Path file = WORLDS_DIR.resolve(safeKey + ".json");
		if (Files.exists(file)) {
			try {
				WorldLedger parsed = GSON.fromJson(Files.readString(file), WorldLedger.class);
				if (parsed != null) {
					if (parsed.deaths == null) {
						parsed.deaths = new ArrayList<>();
					}
					this.ledger = parsed;
					return;
				}
			} catch (Exception ignored) {
			}
		}
		this.ledger = new WorldLedger();
		save();
	}

	public synchronized void save() {
		try {
			Files.createDirectories(WORLDS_DIR);
			Path file = WORLDS_DIR.resolve(activeWorldKey + ".json");
			Files.writeString(file, GSON.toJson(ledger));
		} catch (IOException ignored) {
		}
	}

	public synchronized DeathRecord addDeath(DeathRecord record) {
		long now = record.epochMillis > 0 ? record.epochMillis : System.currentTimeMillis();
		if (!ledger.deaths.isEmpty()) {
			long prev = ledger.deaths.get(0).epochMillis;
			long streak = Math.max(0L, (now - prev) / 1000L);
			if (streak > ledger.longestStreakSeconds) {
				ledger.longestStreakSeconds = streak;
			}
		} else {
			long streak = Math.max(0L, (now - ledger.firstJoinedMillis) / 1000L);
			if (streak > ledger.longestStreakSeconds) {
				ledger.longestStreakSeconds = streak;
			}
		}

		record.id = ledger.nextId++;
		ledger.deaths.add(0, record);
		ledger.pinnedDeathId = record.id;
		ledger.beamHiddenForLatest = false;

		pruneHistory();
		save();
		return record;
	}

	private void pruneHistory() {
		int cap = ModConfig.get().maxHistoryPerWorld;
		if (ledger.deaths.size() <= cap) {
			return;
		}
		for (int i = ledger.deaths.size() - 1; i >= 0 && ledger.deaths.size() > cap; i--) {
			DeathRecord r = ledger.deaths.get(i);
			if (!r.starred && r.id != ledger.pinnedDeathId) {
				ledger.deaths.remove(i);
			}
		}
	}

	public synchronized List<DeathRecord> getDeaths() {
		return Collections.unmodifiableList(new ArrayList<>(ledger.deaths));
	}

	public synchronized Optional<DeathRecord> getById(int id) {
		for (DeathRecord r : ledger.deaths) {
			if (r.id == id) {
				return Optional.of(r);
			}
		}
		return Optional.empty();
	}

	public synchronized Optional<DeathRecord> getLatest() {
		return ledger.deaths.isEmpty() ? Optional.empty() : Optional.of(ledger.deaths.get(0));
	}

	public synchronized Optional<DeathRecord> getActiveWaypoint() {
		if (ledger.beamHiddenForLatest && ledger.pinnedDeathId < 0) {
			return Optional.empty();
		}
		if (ledger.pinnedDeathId > 0) {
			Optional<DeathRecord> pinned = getById(ledger.pinnedDeathId);
			if (pinned.isPresent()) {
				return pinned;
			}
		}
		if (ledger.beamHiddenForLatest) {
			return Optional.empty();
		}
		return getLatest();
	}

	public synchronized List<DeathRecord> getMultiBeamTargets(String dimension, int limit) {
		List<DeathRecord> out = new ArrayList<>();
		Optional<DeathRecord> active = getActiveWaypoint();
		active.ifPresent(r -> {
			if (dimension.equals(r.dimension)) {
				out.add(r);
			}
		});
		for (DeathRecord r : ledger.deaths) {
			if (out.size() >= limit) {
				break;
			}
			if (!r.recovered && dimension.equals(r.dimension) && !out.contains(r)) {
				out.add(r);
			}
		}
		return out;
	}

	public synchronized void pinDeath(int id) {
		ledger.pinnedDeathId = id;
		ledger.beamHiddenForLatest = false;
		save();
	}

	public synchronized void clearActiveBeam() {
		ledger.pinnedDeathId = -1;
		ledger.beamHiddenForLatest = true;
		save();
	}

	public synchronized void markRecovered(int id) {
		getById(id).ifPresent(r -> {
			if (!r.recovered) {
				r.recovered = true;
				r.recoveredAtMillis = System.currentTimeMillis();
				if (ModConfig.get().autoClearOnArrival && ledger.pinnedDeathId == r.id) {
					ledger.pinnedDeathId = -1;
					ledger.beamHiddenForLatest = true;
				}
				save();
			}
		});
	}

	public synchronized void toggleStar(int id) {
		getById(id).ifPresent(r -> {
			r.starred = !r.starred;
			save();
		});
	}

	public synchronized void setNote(int id, String note) {
		getById(id).ifPresent(r -> {
			r.note = note == null ? "" : note.trim();
			save();
		});
	}

	public synchronized void deleteDeath(int id) {
		ledger.deaths.removeIf(r -> r.id == id);
		if (ledger.pinnedDeathId == id) {
			ledger.pinnedDeathId = -1;
		}
		save();
	}

	public synchronized int countNearbyDeaths(String dimension, double x, double y, double z, double radius) {
		int count = 0;
		for (DeathRecord r : ledger.deaths) {
			if (dimension.equals(r.dimension) && r.distanceTo(x, y, z) <= radius) {
				count++;
			}
		}
		return count;
	}

	public synchronized DeathStats computeStats() {
		int total = ledger.deaths.size();
		int recovered = 0;
		long recoverySum = 0;
		int recoverySamples = 0;

		Map<String, Integer> causeCounts = new HashMap<>();
		Map<String, Integer> dimCounts = new HashMap<>();
		Map<String, Integer> yBandCounts = new HashMap<>();

		for (DeathRecord r : ledger.deaths) {
			if (r.recovered) {
				recovered++;
				long dur = r.recoveryDurationSeconds();
				if (dur >= 0) {
					recoverySum += dur;
					recoverySamples++;
				}
			}
			String causeKey = normalizeCause(r.cause);
			causeCounts.merge(causeKey, 1, Integer::sum);
			dimCounts.merge(r.shortDimension(), 1, Integer::sum);
			yBandCounts.merge(yBandLabel(r.blockY()), 1, Integer::sum);
		}

		long now = System.currentTimeMillis();
		long currentStreak = total == 0
				? Math.max(0L, (now - ledger.firstJoinedMillis) / 1000L)
				: Math.max(0L, (now - ledger.deaths.get(0).epochMillis) / 1000L);
		long longest = Math.max(ledger.longestStreakSeconds, currentStreak);
		long avgRec = recoverySamples == 0 ? -1 : recoverySum / recoverySamples;

		int cursedClusters = countCursedClusters(ModConfig.get().cursedZoneRadius);

		return new DeathStats(
				total,
				recovered,
				currentStreak,
				longest,
				avgRec,
				topKey(causeCounts, "None"),
				topKey(dimCounts, "None"),
				topKey(yBandCounts, "None"),
				cursedClusters
		);
	}

	private int countCursedClusters(double radius) {
		List<DeathRecord> visited = new ArrayList<>();
		int clusters = 0;
		for (DeathRecord r : ledger.deaths) {
			boolean nearExisting = false;
			for (DeathRecord v : visited) {
				if (r.dimension != null && r.dimension.equals(v.dimension) && r.distanceTo(v.x, v.y, v.z) <= radius) {
					nearExisting = true;
					break;
				}
			}
			if (!nearExisting) {
				int members = 0;
				for (DeathRecord other : ledger.deaths) {
					if (r.dimension != null && r.dimension.equals(other.dimension) && r.distanceTo(other.x, other.y, other.z) <= radius) {
						members++;
					}
				}
				if (members >= 2) {
					clusters++;
					visited.add(r);
				}
			}
		}
		return clusters;
	}

	public synchronized Path exportMarkdown() throws IOException {
		Files.createDirectories(EXPORTS_DIR);
		String filename = activeWorldKey + "_" + FILE_FMT.format(Instant.now()) + ".md";
		Path out = EXPORTS_DIR.resolve(filename);
		StringBuilder sb = new StringBuilder();
		sb.append("# Death Waypoint Plus Ledger - ").append(activeWorldKey).append("\n\n");
		for (DeathRecord r : ledger.deaths) {
			sb.append("## Death #").append(r.id).append(" (").append(r.timestamp).append(")\n");
			sb.append("- **Coords:** ").append(r.coordsString()).append(" (").append(r.shortDimension()).append(")\n");
			sb.append("- **Cause:** ").append(r.cause).append("\n");
			sb.append("- **Biome:** ").append(r.biome).append(" | **XP:** ").append(r.xpLevel)
					.append(" | **Loot Score:** ").append(r.lootScore)
					.append(" (").append(LootAnalyzer.lootTierLabel(r.lootScore)).append(")\n");
			sb.append("- **Status:** ").append(r.recovered ? "Recovered" : "Unrecovered");
			if (r.note != null && !r.note.isBlank()) {
				sb.append(" | **Note:** ").append(r.note);
			}
			sb.append("\n");
			if (r.lostItems != null && !r.lostItems.isEmpty()) {
				sb.append("- **Lost Items (").append(r.lostItems.size()).append(" stacks):**\n");
				for (ItemSnapshot item : r.lostItems) {
					sb.append("  - [").append(item.slotLabel()).append("] ").append(item.count()).append("x ").append(item.label());
					if (!item.enchantments().isEmpty()) {
						sb.append(" {").append(String.join(", ", item.enchantments())).append("}");
					}
					sb.append("\n");
				}
			}
			sb.append("\n");
		}
		Files.writeString(out, sb.toString());
		return out;
	}

	public synchronized Path exportCsv() throws IOException {
		Files.createDirectories(EXPORTS_DIR);
		String filename = activeWorldKey + "_" + FILE_FMT.format(Instant.now()) + ".csv";
		Path out = EXPORTS_DIR.resolve(filename);
		StringBuilder sb = new StringBuilder();
		sb.append("id,timestamp,dimension,x,y,z,cause,hazard,xp_level,loot_score,lost_stacks,recovered,starred,note\n");
		for (DeathRecord r : ledger.deaths) {
			sb.append(r.id).append(',')
					.append(csv(r.timestamp)).append(',')
					.append(csv(r.shortDimension())).append(',')
					.append(r.blockX()).append(',')
					.append(r.blockY()).append(',')
					.append(r.blockZ()).append(',')
					.append(csv(r.cause)).append(',')
					.append(r.hazardLevel.name()).append(',')
					.append(r.xpLevel).append(',')
					.append(r.lootScore).append(',')
					.append(r.lostItems == null ? 0 : r.lostItems.size()).append(',')
					.append(r.recovered).append(',')
					.append(r.starred).append(',')
					.append(csv(r.note)).append('\n');
		}
		Files.writeString(out, sb.toString());
		return out;
	}

	private static String csv(String s) {
		if (s == null) return "\"\"";
		return "\"" + s.replace("\"", "\"\"") + "\"";
	}

	private static String topKey(Map<String, Integer> map, String fallback) {
		return map.entrySet().stream()
				.max(Comparator.comparingInt(Map.Entry::getValue))
				.map(e -> e.getKey() + " (" + e.getValue() + ")")
				.orElse(fallback);
	}

	private static String normalizeCause(String cause) {
		if (cause == null || cause.isBlank()) return "Unknown";
		int space = cause.indexOf(' ');
		String trimmed = space > 0 ? cause.substring(space + 1).trim() : cause.trim();
		return trimmed.length() > 36 ? trimmed.substring(0, 36) + "..." : trimmed;
	}

	private static String yBandLabel(int y) {
		if (y < 0) return "Deepslate (<0)";
		if (y < 60) return "Caves (0-59)";
		if (y < 120) return "Surface (60-119)";
		return "High Altitude (120+)";
	}

	private static String sanitizeKey(String raw) {
		if (raw == null || raw.isBlank()) {
			return "default";
		}
		return raw.toLowerCase().replaceAll("[^a-z0-9._-]+", "_");
	}
}
