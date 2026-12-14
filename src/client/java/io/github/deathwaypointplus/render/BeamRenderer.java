package io.github.deathwaypointplus.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.deathwaypointplus.config.ModConfig;
import io.github.deathwaypointplus.data.DeathRecord;
import io.github.deathwaypointplus.data.DeathStore;
import io.github.deathwaypointplus.data.PortalMath;
import io.github.deathwaypointplus.data.Vec3Record;
import io.github.deathwaypointplus.tracker.DeathTracker;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

public final class BeamRenderer {
	private BeamRenderer() {
	}

	public static void onCollectSubmits(LevelSubmitContext ctx) {
		ModConfig cfg = ModConfig.get();
		if (!cfg.beamEnabled) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		if (player == null || client.level == null) {
			return;
		}

		CameraRenderState cam = ctx.levelState().cameraRenderState;
		if (cam == null || !cam.initialized || cam.pos == null) {
			return;
		}

		PoseStack poseStack = ctx.poseStack();
		SubmitNodeCollector collector = ctx.submitNodeCollector();
		String currentDim = client.level.dimension().identifier().toString();
		float animTime = (float) (ctx.levelState().gameTime % 24000L) + ctx.levelState().worldPartialTicks;

		if (cfg.multiBeamMode) {
			List<DeathRecord> targets = DeathStore.get().getMultiBeamTargets(currentDim, cfg.multiBeamLimit);
			for (int i = 0; i < targets.size(); i++) {
				boolean primary = (i == 0);
				renderDeathWaypoint(poseStack, collector, cam, player, targets.get(i), cfg, animTime, primary);
			}
			return;
		}

		Optional<DeathRecord> activeOpt = DeathStore.get().getActiveWaypoint();
		if (activeOpt.isEmpty()) {
			return;
		}

		DeathRecord active = activeOpt.get();
		if (currentDim.equals(active.dimension)) {
			renderDeathWaypoint(poseStack, collector, cam, player, active, cfg, animTime, true);
		} else if (DeathTracker.get().isPortalTargetPinned()) {
			PortalMath.convertForDimension(active, currentDim).ifPresent(target ->
					renderPortalTarget(poseStack, collector, cam, player, target, cfg, animTime));
		}
	}

	private static void renderDeathWaypoint(
			PoseStack poseStack,
			SubmitNodeCollector collector,
			CameraRenderState cam,
			LocalPlayer player,
			DeathRecord rec,
			ModConfig cfg,
			float animTime,
			boolean primary
	) {
		int argb = resolveBeamColor(rec, cfg, primary);
		float pulse = 1.0f + 0.08f * (float) Math.sin(animTime * 0.12f);
		float innerR = cfg.beamInnerRadius * (primary ? pulse : 0.72f);
		float outerR = cfg.beamOuterRadius * (primary ? pulse : 0.72f);

		double rx = rec.x - cam.pos.x;
		double ry = rec.y - cam.pos.y;
		double rz = rec.z - cam.pos.z;

		poseStack.pushPose();
		poseStack.translate(rx - 0.5, ry - 0.25, rz - 0.5);
		BeaconRenderer.submitBeaconBeam(
				poseStack,
				collector,
				BeaconRenderer.BEAM_LOCATION,
				1.0f,
				animTime,
				0,
				cfg.beamHeight,
				argb,
				innerR,
				outerR
		);
		poseStack.popPose();

		if (cfg.showGroundRing) {
			submitGroundRing(poseStack, collector, rx, ry + 0.08, rz, primary ? 1.15f : 0.75f, argb, animTime);
		}

		if (primary && cfg.showSafeAnchor && rec.lastSafePos != null) {
			double safeGap = rec.lastSafePos.distanceTo(rec.x, rec.y, rec.z);
			if (safeGap >= 3.5) {
				double sx = rec.lastSafePos.x() - cam.pos.x;
				double sy = rec.lastSafePos.y() - cam.pos.y;
				double sz = rec.lastSafePos.z() - cam.pos.z;
				int safeColor = 0xCC2EF2D6;
				poseStack.pushPose();
				poseStack.translate(sx - 0.5, sy, sz - 0.5);
				BeaconRenderer.submitBeaconBeam(
						poseStack,
						collector,
						BeaconRenderer.BEAM_LOCATION,
						1.0f,
						animTime * 0.8f,
						0,
						22,
						safeColor,
						0.07f,
						0.13f
				);
				poseStack.popPose();
				submitGroundRing(poseStack, collector, sx, sy + 0.06, sz, 0.75f, safeColor, animTime);
			}
		}

		if (primary && cfg.showBlackBoxTrail && rec.blackBoxPath != null && rec.blackBoxPath.size() >= 2) {
			submitBlackBoxTrail(poseStack, collector, cam.pos, rec.blackBoxPath);
		}

		if (cfg.showHologramLabel) {
			double dist = rec.distanceTo(player.getX(), player.getY(), player.getZ());
			int dy = rec.blockY() - player.blockPosition().getY();
			String elev = dy > 3 ? " ▲+" + dy : (dy < -3 ? " ▼" + dy : "");
			String label = "#" + rec.id + " (" + (int) Math.round(dist) + "m" + elev + ")";

			// Clamp billboard position to keep distant tags legible
			Vec3 toWaypoint = new Vec3(rx, ry + 2.6, rz);
			double len = toWaypoint.length();
			Vec3 anchor = len > 48.0 ? toWaypoint.scale(48.0 / len) : toWaypoint;

			poseStack.pushPose();
			collector.submitNameTag(
					poseStack,
					anchor,
					0,
					Component.literal(label),
					true,
					0xF000F0,
					cam
			);
			poseStack.popPose();
		}
	}

	private static void renderPortalTarget(
			PoseStack poseStack,
			SubmitNodeCollector collector,
			CameraRenderState cam,
			LocalPlayer player,
			PortalMath.PortalTarget target,
			ModConfig cfg,
			float animTime
	) {
		double rx = target.x() - cam.pos.x;
		double ry = target.y() - cam.pos.y;
		double rz = target.z() - cam.pos.z;
		int portalColor = 0xE0B44CFF;

		poseStack.pushPose();
		poseStack.translate(rx - 0.5, ry - 0.25, rz - 0.5);
		BeaconRenderer.submitBeaconBeam(
				poseStack,
				collector,
				BeaconRenderer.BEAM_LOCATION,
				1.0f,
				animTime,
				0,
				cfg.beamHeight,
				portalColor,
				cfg.beamInnerRadius * 0.9f,
				cfg.beamOuterRadius * 0.9f
		);
		poseStack.popPose();

		submitGroundRing(poseStack, collector, rx, ry + 0.08, rz, 1.0f, portalColor, animTime);

		if (cfg.showHologramLabel) {
			double dist = Math.sqrt(
					Math.pow(target.x() - player.getX(), 2)
							+ Math.pow(target.y() - player.getY(), 2)
							+ Math.pow(target.z() - player.getZ(), 2)
			);
			Vec3 toTarget = new Vec3(rx, ry + 2.4, rz);
			double len = toTarget.length();
			Vec3 anchor = len > 48.0 ? toTarget.scale(48.0 / len) : toTarget;
			poseStack.pushPose();
			collector.submitNameTag(
					poseStack,
					anchor,
					0,
					Component.literal(target.label() + " (" + (int) Math.round(dist) + "m)"),
					true,
					0xF000F0,
					cam
			);
			poseStack.popPose();
		}
	}

	private static void submitGroundRing(
			PoseStack poseStack,
			SubmitNodeCollector collector,
			double cx,
			double cy,
			double cz,
			float baseRadius,
			int argb,
			float animTime
	) {
		float radius = baseRadius + 0.12f * (float) Math.sin(animTime * 0.14f);
		int segments = 28;
		int r = (argb >> 16) & 0xFF;
		int g = (argb >> 8) & 0xFF;
		int b = argb & 0xFF;

		poseStack.pushPose();
		poseStack.translate(cx, cy, cz);
		collector.submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, vc) -> {
			for (int i = 0; i < segments; i++) {
				double a0 = (Math.PI * 2.0 * i) / segments;
				double a1 = (Math.PI * 2.0 * (i + 1)) / segments;
				float x0 = (float) (Math.cos(a0) * radius);
				float z0 = (float) (Math.sin(a0) * radius);
				float x1 = (float) (Math.cos(a1) * radius);
				float z1 = (float) (Math.sin(a1) * radius);
				emitLine(pose, vc, x0, 0.0f, z0, x1, 0.0f, z1, r, g, b, 235);
			}
		});
		poseStack.popPose();
	}

	private static void submitBlackBoxTrail(
			PoseStack poseStack,
			SubmitNodeCollector collector,
			Vec3 camPos,
			List<Vec3Record> path
	) {
		poseStack.pushPose();
		collector.submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, vc) -> {
			int count = path.size();
			for (int i = 0; i < count - 1; i++) {
				Vec3Record p0 = path.get(i);
				Vec3Record p1 = path.get(i + 1);
				float t = (float) i / Math.max(1, count - 1);
				int r = (int) (90 + 165 * t);
				int g = (int) (220 - 150 * t);
				int b = (int) (255 - 165 * t);
				int a = (int) (90 + 150 * t);
				emitLine(
						pose, vc,
						(float) (p0.x() - camPos.x), (float) (p0.y() + 0.55 - camPos.y), (float) (p0.z() - camPos.z),
						(float) (p1.x() - camPos.x), (float) (p1.y() + 0.55 - camPos.y), (float) (p1.z() - camPos.z),
						r, g, b, a
				);
			}
		});
		poseStack.popPose();
	}

	private static void emitLine(
			PoseStack.Pose pose,
			VertexConsumer vc,
			float x0, float y0, float z0,
			float x1, float y1, float z1,
			int r, int g, int b, int a
	) {
		float dx = x1 - x0;
		float dy = y1 - y0;
		float dz = z1 - z0;
		float inv = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		float nx = inv > 1e-5f ? dx / inv : 0.0f;
		float ny = inv > 1e-5f ? dy / inv : 1.0f;
		float nz = inv > 1e-5f ? dz / inv : 0.0f;

		vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setNormal(pose, nx, ny, nz).setLineWidth(2.0f);
		vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setNormal(pose, nx, ny, nz).setLineWidth(2.0f);
	}

	public static int resolveBeamColor(DeathRecord rec, ModConfig cfg, boolean primary) {
		int rgb;
		switch (cfg.colorMode) {
			case CUSTOM -> rgb = cfg.customBeamColor & 0xFFFFFF;
			case HAZARD -> rgb = switch (rec.hazardLevel) {
				case VOID -> 0xB84DFF;
				case LAVA_FIRE -> 0xFF6B2B;
				case EXPLOSION -> 0xFFD038;
				case NONE -> 0x4CE1FF;
			};
			case DIMENSION -> rgb = switch (rec.dimension == null ? "" : rec.dimension) {
				case "minecraft:the_nether" -> 0xFF5A36;
				case "minecraft:the_end" -> 0xC66BFF;
				default -> 0x4CE1FF;
			};
			default -> rgb = 0x4CE1FF;
		}
		int alpha = primary ? 0xE8 : 0x99;
		return (alpha << 24) | rgb;
	}
}
