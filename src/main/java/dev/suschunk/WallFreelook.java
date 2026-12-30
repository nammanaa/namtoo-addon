package dev.suschunk;

import meteordevelopment.meteorclient.events.world.ChunkOcclusionEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.render.CameraTweaks;
import meteordevelopment.meteorclient.systems.modules.render.FreeLook;
import meteordevelopment.orbit.EventHandler;

/** Meteor's Free Look, optionally with the camera passing through walls. */
public class WallFreelook extends Module {
    private final Setting<Boolean> throughWalls = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("see-through-walls").description("Camera is not stopped by blocks. Re-enable module to apply.").defaultValue(true).build());

    private FreeLook.Mode oldMode;
    private boolean oldPerspectiveToggle;
    private boolean started, seeThrough, lookWasOn, tweaksWasOn, oldClip;

    public WallFreelook() {
        super(SusChunkAddon.CATEGORY, "namtoo-freelook", "Free look that can see through walls.");
    }

    @Override
    public void onActivate() {
        started = false;
        if (mc.player == null) return;
        FreeLook look = Modules.get().get(FreeLook.class);
        lookWasOn = look.isActive();
        // Camera mode turns only the camera; Meteor's default "Player" mode turns your character.
        oldMode = look.mode.get();
        oldPerspectiveToggle = look.togglePerspective.get();
        if (lookWasOn) look.disable();
        look.mode.set(FreeLook.Mode.Camera);
        look.togglePerspective.set(true);
        look.enable();

        seeThrough = throughWalls.get();
        if (seeThrough) {
            CameraTweaks tweaks = Modules.get().get(CameraTweaks.class);
            Setting<Boolean> clip = tweaks.settings.get("clip", Boolean.class);
            tweaksWasOn = tweaks.isActive();
            oldClip = clip.get();
            clip.set(true);
            if (!tweaksWasOn) tweaks.enable();
            mc.worldRenderer.reload();
        }
        started = true;
    }

    @Override
    public void onDeactivate() {
        if (!started) return;
        started = false;
        FreeLook look = Modules.get().get(FreeLook.class);
        if (look.isActive()) look.disable();
        look.mode.set(oldMode);
        look.togglePerspective.set(oldPerspectiveToggle);
        if (lookWasOn) look.enable();
        if (seeThrough) {
            CameraTweaks tweaks = Modules.get().get(CameraTweaks.class);
            tweaks.settings.get("clip", Boolean.class).set(oldClip);
            if (!tweaksWasOn && tweaks.isActive()) tweaks.disable();
            mc.execute(mc.worldRenderer::reload);
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!started || !Modules.get().get(FreeLook.class).isActive()) toggle();
    }

    @EventHandler
    private void onOcclusion(ChunkOcclusionEvent event) {
        if (seeThrough) event.cancel();
    }
}
