package dev.suschunk;

import meteordevelopment.meteorclient.events.meteor.MouseScrollEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.render.Freecam;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;

/** Drives Meteor's Freecam, adding reliable wheel speed control and a sit option. */
public class BetterFreecam extends Module {
    private enum Sit { Off, Sneak, Command }

    private final SettingGroup general = settings.getDefaultGroup();
    private final Setting<Double> speed = general.add(new DoubleSetting.Builder()
        .name("speed").description("Starting speed.").defaultValue(1).range(0.1, 10).sliderRange(0.1, 5).build());
    private final Setting<Double> step = general.add(new DoubleSetting.Builder()
        .name("scroll-step").description("Speed change per wheel notch.").defaultValue(0.25).range(0.05, 2).sliderRange(0.05, 1).build());
    private final Setting<Sit> sit = general.add(new EnumSetting.Builder<Sit>()
        .name("sit").description("What your character does when freecam starts.").defaultValue(Sit.Off).build());
    private final Setting<String> command = general.add(new StringSetting.Builder()
        .name("sit-command").description("Server command, without the slash.").defaultValue("sit")
        .visible(() -> sit.get() == Sit.Command).build());

    private final Setting<Boolean> mineFromPlayer = general.add(new BoolSetting.Builder()
        .name("mine-where-player-looks").description("Mining and using target what your character faces, not the camera.").defaultValue(true).build());
    private final Setting<Boolean> autoMine = general.add(new BoolSetting.Builder()
        .name("auto-mine").description("Keep mining without holding the mouse.").defaultValue(false).build());

    private boolean holdingAttack;
    private double current, oldSpeed;
    private boolean oldSneak, started;

    public BetterFreecam() {
        super(SusChunkAddon.CATEGORY, "namtoo-freecam", "Freecam with scroll speed and sitting.");
    }

    @Override
    public void onActivate() {
        started = false;
        if (mc.player == null) return;
        Freecam freecam = Modules.get().get(Freecam.class);
        if (freecam.isActive()) freecam.disable();

        Setting<Double> fcSpeed = freecam.settings.get("speed", Double.class);
        Setting<Boolean> fcSneak = freecam.settings.get("stay-sneaking", Boolean.class);
        oldSpeed = fcSpeed.get();
        oldSneak = fcSneak.get();
        current = speed.get();
        fcSpeed.set(current);
        fcSneak.set(sit.get() == Sit.Sneak);

        if (sit.get() == Sit.Command) mc.player.networkHandler.sendChatCommand(command.get());
        // Freecam remembers whether sneak was held at the moment it starts.
        if (sit.get() == Sit.Sneak) mc.options.sneakKey.setPressed(true);
        freecam.enable();
        started = true;
    }

    public boolean aimsFromPlayer() {
        return isActive() && started && mineFromPlayer.get();
    }

    private void releaseAttack() {
        if (holdingAttack) mc.options.attackKey.setPressed(false);
        holdingAttack = false;
    }

    @Override
    public void onDeactivate() {
        releaseAttack();
        if (!started) return;
        started = false;
        Freecam freecam = Modules.get().get(Freecam.class);
        if (freecam.isActive()) freecam.disable();
        freecam.settings.get("speed", Double.class).set(oldSpeed);
        freecam.settings.get("stay-sneaking", Boolean.class).set(oldSneak);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!started || !Modules.get().get(Freecam.class).isActive()) {
            toggle();
            return;
        }
        if (autoMine.get() && mc.currentScreen == null) {
            mc.options.attackKey.setPressed(true);
            holdingAttack = true;
        } else releaseAttack();
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onScroll(MouseScrollEvent event) {
        if (!started || mc.currentScreen != null || event.value == 0) return;
        current = Math.max(0.1, Math.min(10, current + Math.signum(event.value) * step.get()));
        Modules.get().get(Freecam.class).settings.get("speed", Double.class).set(current);
        event.cancel();
    }

    @Override
    public String getInfoString() {
        return String.format("%.2f", current);
    }
}
