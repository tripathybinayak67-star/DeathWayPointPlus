package io.github.deathwaypointplus.data;

import java.util.Optional;

public final class PortalMath {
	public record PortalTarget(double x, double y, double z, String targetDimension, String label) {
		public int blockX() {
			return (int) Math.floor(x);
		}

		public int blockY() {
			return (int) Math.floor(y);
		}

		public int blockZ() {
			return (int) Math.floor(z);
		}

		public String coordsString() {
			return blockX() + ", " + blockY() + ", " + blockZ();
		}
	}

	private PortalMath() {
	}

	public static Optional<PortalTarget> convertForDimension(DeathRecord record, String currentDimension) {
		if (record == null || record.dimension == null || currentDimension == null) {
			return Optional.empty();
		}
		if (record.dimension.equals(currentDimension)) {
			return Optional.empty();
		}
		if ("minecraft:overworld".equals(record.dimension) && "minecraft:the_nether".equals(currentDimension)) {
			double ny = Math.max(16.0, Math.min(118.0, record.y));
			return Optional.of(new PortalTarget(record.x / 8.0, ny, record.z / 8.0, currentDimension, "Nether Portal Link"));
		}
		if ("minecraft:the_nether".equals(record.dimension) && "minecraft:overworld".equals(currentDimension)) {
			double oy = Math.max(64.0, Math.min(128.0, record.y));
			return Optional.of(new PortalTarget(record.x * 8.0, oy, record.z * 8.0, currentDimension, "Overworld Portal Link"));
		}
		return Optional.empty();
	}
}
