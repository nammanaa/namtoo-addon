package dev.suschunk;

import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;

public class SusChunkAddon extends MeteorAddon {
    public static final Category CATEGORY = new Category("namtoo gooning");

    @Override
    public void onInitialize() {
        Modules.get().add(new SusChunkFinder());
        Modules.get().add(new BetterFreecam());
        Modules.get().add(new WallFreelook());
    }

    @Override
    public void onRegisterCategories() {
        Modules.registerCategory(CATEGORY);
    }

    @Override
    public String getPackage() {
        return "dev.suschunk";
    }
}
