package io.github.deathwaypointplus.mixin;

import io.github.deathwaypointplus.tracker.DeathTracker;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DeathScreen.class)
public abstract class DeathScreenMixin {
	@Inject(method = "<init>", at = @At("RETURN"))
	private void dwp$onDeathScreenInit(Component causeOfDeath, boolean hardcore, LocalPlayer player, CallbackInfo ci) {
		DeathTracker.get().onDeathScreenOpen(causeOfDeath, player);
	}
}
