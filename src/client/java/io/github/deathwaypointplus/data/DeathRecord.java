package io.github.deathwaypointplus.data;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public final class DeathRecord {
	public enum HazardLevel {
		NONE,
		LAVA_FIRE,
		VOID,
		EXPLOSION
	}

	private static final DateTimeFormatter FMT = DateTimeFormatter
			.ofPattern("yyyy-MM-dd HH:mm:ss")
			.withZone(ZoneId.systemDefault());

	public int id;
	public long epochMillis;
	public String timestamp;
	public double x;
	public double y;
	public double z;
	public String dimension;
	public String biome;
	public String weather;
	public long dayTime;
	public String cause;
	public HazardLevel hazardLevel = HazardLevel.NONE;
	public int xpLevel;
	public int lootScore;
	public String recoveryTip;

	public boolean recovered;
	public long recoveredAtMillis;
	public boolean starred;
	public String note = "";

	public double despawnElapsedSeconds;
	public Vec3Record lastSafePos;
	public List<Vec3Record> blackBoxPath = new ArrayList<>();
	public List<ItemSnapshot> lostItems = new ArrayList<>();

	public DeathRecord() {
	}

	public static String formatTimestamp(long millis) {
		return FMT.format(Instant.ofEpochMilli(millis));
	}

	public int blockX() {
		return (int) Math.floor(x);
	}

	public int blockY() {
		return (int) Math.floor(y);
	}

	public int blockZ() {
		return (int) Math.floor(z);
	}

	public double distanceTo(double px, double py, double pz) {
		double dx = x - px;
		double dy = y - py;
		double dz = z - pz;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	public double horizontalDistanceTo(double px, double pz) {
		double dx = x - px;
		double dz = z - pz;
		return Math.sqrt(dx * dx + dz * dz);
	}

	public double remainingDespawnSeconds() {
		return Math.max(0.0, 300.0 - despawnElapsedSeconds);
	}

	public boolean isDespawnExpired() {
		return despawnElapsedSeconds >= 300.0;
	}

	public String shortDimension() {
		if (dimension == null) {
			return "Unknown";
		}
		return switch (dimension) {
			case "minecraft:overworld" -> "Overworld";
			case "minecraft:the_nether" -> "Nether";
			case "minecraft:the_end" -> "The End";
			default -> dimension.contains(":") ? dimension.substring(dimension.indexOf(':') + 1) : dimension;
		};
	}

	public int totalItemCount() {
		int sum = 0;
		if (lostItems != null) {
			for (ItemSnapshot item : lostItems) {
				sum += item.count();
			}
		}
		return sum;
	}

	public String coordsString() {
		return blockX() + ", " + blockY() + ", " + blockZ();
	}

	public long recoveryDurationSeconds() {
		if (!recovered || recoveredAtMillis <= epochMillis) {
			return -1;
		}
		return (recoveredAtMillis - epochMillis) / 1000L;
	}
}
