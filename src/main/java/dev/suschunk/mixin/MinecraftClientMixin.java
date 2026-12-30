package dev.suschunk.mixin;

import dev.suschunk.BetterFreecam;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {
    /** Runs just before mining and using are processed, after the camera-based target was chosen. */
    @Inject(method = "handleInputEvents", at = @At("HEAD"))
    private void namtoo$aimFromPlayer(CallbackInfo ci) {
        MinecraftClient client = (MinecraftClient) (Object) this;
        BetterFreecam freecam = Modules.get().get(BetterFreecam.class);
        if (client.player == null || freecam == null || !freecam.aimsFromPlayer()) return;

        client.crosshairTarget = client.player.raycast(client.player.getBlockInteractionRange(), 1.0f, false);
    }
}
