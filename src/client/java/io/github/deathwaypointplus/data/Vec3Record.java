package io.github.deathwaypointplus.data;

import net.minecraft.world.phys.Vec3;

public record Vec3Record(double x, double y, double z) {
	public Vec3 toVec3() {
		return new Vec3(x, y, z);
	}

	public double distanceTo(double ox, double oy, double oz) {
		double dx = x - ox;
		double dy = y - oy;
		double dz = z - oz;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}
}
