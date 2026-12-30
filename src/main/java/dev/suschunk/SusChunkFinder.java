package dev.suschunk;

import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.BlockUpdateEvent;
import meteordevelopment.meteorclient.events.world.ChunkDataEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.WorldChunk;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

public class SusChunkFinder extends Module {
    private static final int LINK = 10; // budding blocks this close belong to the same geode

    private final SettingGroup general = settings.getDefaultGroup();
    private final SettingGroup features = settings.createGroup("Features");
    private final SettingGroup render = settings.createGroup("Render");

    private final Setting<Integer> range = intSetting(general, "range", "Scan radius in chunks.", 16, 4, 32);
    private final Setting<Integer> perTick = intSetting(general, "chunks-per-tick", "Scan speed. Lower this if you stutter.", 8, 1, 64);
    private final Setting<Boolean> sound = bool(general, "sound", "Play an alert sound.", true);
    private final Setting<Boolean> chat = bool(general, "chat-message", "Print coordinates and reason.", true);

    private final Setting<Boolean> vines = bool(features, "vines", "Detect long vines and cave vines.", true);
    private final Setting<Integer> vineLength = intSetting(features, "vine-min-length", "Height for a vine column to count.", 20, 2, 64);
    private final Setting<Integer> vineCount = intSetting(features, "vine-min-columns", "Qualifying columns needed.", 3, 1, 64);
    private final Setting<Boolean> kelp = bool(features, "kelp", "Detect tall kelp.", true);
    private final Setting<Integer> kelpLength = intSetting(features, "kelp-min-length", "Height for a kelp column to count.", 20, 2, 26);
    private final Setting<Integer> kelpCount = intSetting(features, "kelp-min-columns", "Qualifying columns needed.", 5, 1, 64);
    private final Setting<Boolean> bamboo = bool(features, "bamboo", "Detect tall bamboo.", true);
    private final Setting<Integer> bambooLength = intSetting(features, "bamboo-min-length", "Height for a stalk to count.", 15, 2, 16);
    private final Setting<Integer> bambooCount = intSetting(features, "bamboo-min-stalks", "Qualifying stalks needed.", 8, 1, 128);
    private final Setting<Boolean> beehives = bool(features, "beehives", "Detect filled hives and nests.", true);
    private final Setting<Integer> hiveLevel = intSetting(features, "beehive-min-level", "Minimum honey level.", 5, 0, 5);
    private final Setting<Integer> hiveCount = intSetting(features, "beehive-min-count", "Qualifying hives needed.", 1, 1, 16);
    private final Setting<Boolean> amethyst = bool(features, "amethyst", "Detect clusters of geodes.", true);
    private final Setting<Integer> geodeCount = intSetting(features, "geode-min-count", "Geodes needed within the geode radius.", 2, 1, 10);
    private final Setting<Integer> geodeRadius = intSetting(features, "geode-radius", "Radius in chunks for counting geodes.", 2, 0, 4);

    private final Setting<Boolean> dripstone = bool(features, "dripstone", "Long pointed dripstone (weak signal).", true);
    private final Setting<Integer> dripLength = intSetting(features, "dripstone-min-length", "Length for a column to count.", 7, 2, 16);
    private final Setting<Integer> dripCount = intSetting(features, "dripstone-min-columns", "Qualifying columns needed.", 5, 1, 64);
    private final Setting<Boolean> grownKelp = bool(features, "surfaced-kelp", "Most kelp has grown up to sea level.", true);
    private final Setting<Boolean> farms = bool(features, "cane-and-cactus", "Many 3-high sugar cane or cactus (weak signal).", true);
    private final Setting<Boolean> clusters = bool(features, "amethyst-clusters", "Many fully grown clusters (weak signal).", true);
    private final Setting<Integer> minScore = intSetting(general, "min-score", "Score needed to flag a chunk. Weak signals score 1.", 2, 1, 8);

    private final Setting<SettingColor> fillColor = color("color", "Marker color.", new SettingColor(255, 200, 0, 200));
    private final Setting<SettingColor> hotColor = color("high-score-color", "Marker color for a score of 4 or more.", new SettingColor(255, 40, 40, 200));
    private final Setting<SettingColor> beamColor = color("beam-color", "Beam color.", new SettingColor(255, 60, 60, 80));
    private final Setting<Integer> height = render.add(new IntSetting.Builder()
        .name("height").description("Fixed Y level of the markers.").defaultValue(64).range(-64, 320).sliderRange(-64, 320).build());
    private final Setting<Double> radius = render.add(new DoubleSetting.Builder()
        .name("corner-radius").description("Roundness of the corners.").defaultValue(3).range(0, 7).sliderRange(0, 7).build());

    // Events may arrive off the client thread, so they only append here.
    private final Queue<Long> incoming = new ConcurrentLinkedQueue<>();
    private final LinkedHashSet<Long> pending = new LinkedHashSet<>();
    private final Map<Long, ChunkStats> cache = new HashMap<>();
    private final Map<Long, Integer> sus = new HashMap<>();
    private final Set<Long> alerted = new HashSet<>();
    private World world;
    private int timer;

    public SusChunkFinder() {
        super(SusChunkAddon.CATEGORY, "sus-chunk-finder", "Highlights chunks with noteworthy features.");
    }

    private Setting<Integer> intSetting(SettingGroup group, String name, String desc, int def, int min, int max) {
        return group.add(new IntSetting.Builder().name(name).description(desc).defaultValue(def).range(min, max).sliderRange(min, max).build());
    }

    private Setting<Boolean> bool(SettingGroup group, String name, String desc, boolean def) {
        return group.add(new BoolSetting.Builder().name(name).description(desc).defaultValue(def).build());
    }

    private Setting<SettingColor> color(String name, String desc, SettingColor def) {
        return render.add(new ColorSetting.Builder().name(name).description(desc).defaultValue(def).build());
    }

    @Override
    public void onActivate() {
        reset();
    }

    @Override
    public void onDeactivate() {
        reset();
    }

    private void reset() {
        incoming.clear();
        pending.clear();
        cache.clear();
        sus.clear();
        alerted.clear();
        world = null;
        timer = 0;
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        incoming.add(event.chunk().getPos().toLong());
    }

    @EventHandler
    private void onBlockUpdate(BlockUpdateEvent event) {
        incoming.add(ChunkPos.toLong(event.pos.getX() >> 4, event.pos.getZ() >> 4));
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.world == null || mc.player == null) return;
        if (mc.world != world) {
            reset();
            world = mc.world;
        }

        Long key;
        while ((key = incoming.poll()) != null) {
            if (inRange(key)) pending.add(key);
            else cache.remove(key);
        }

        boolean refresh = timer-- <= 0;
        if (refresh) {
            timer = 20;
            cache.keySet().removeIf(k -> !inRange(k));
            for (Chunk chunk : Utils.chunks()) {
                long k = chunk.getPos().toLong();
                if (inRange(k) && !cache.containsKey(k)) pending.add(k);
            }
        }

        Iterator<Long> it = pending.iterator();
        for (int done = 0; done < perTick.get() && it.hasNext(); ) {
            long k = it.next();
            it.remove();
            if (!inRange(k)) continue;
            WorldChunk chunk = mc.world.getChunkManager().getWorldChunk(ChunkPos.getPackedX(k), ChunkPos.getPackedZ(k));
            if (chunk == null) continue;
            cache.put(k, ChunkStats.scan(chunk));
            done++;
        }

        if (refresh) evaluate();
    }

    private boolean inRange(long key) {
        ChunkPos p = mc.player.getChunkPos();
        return Math.max(Math.abs(ChunkPos.getPackedX(key) - p.x), Math.abs(ChunkPos.getPackedZ(key) - p.z)) <= range.get();
    }

    private void evaluate() {
        Map<Long, Hit> found = new HashMap<>();

        cache.forEach((key, s) -> {
            if (vines.get() && atLeast(s.vines, vineLength.get()) >= vineCount.get()) add(found, key, "vines", 2);
            if (kelp.get() && atLeast(s.kelp, kelpLength.get()) >= kelpCount.get()) add(found, key, "kelp", 2);
            if (bamboo.get() && atLeast(s.bamboo, bambooLength.get()) >= bambooCount.get()) add(found, key, "bamboo", 1);
            if (beehives.get()) {
                int n = 0;
                for (int level = hiveLevel.get(); level <= 5; level++) n += s.hives[level];
                if (n >= hiveCount.get()) add(found, key, "beehive", 3);
            }
            if (dripstone.get() && atLeast(s.dripstone, dripLength.get()) >= dripCount.get()) add(found, key, "dripstone", 1);
            if (grownKelp.get() && s.kelpSeen >= 10 && s.kelpSurfaced * 5 >= s.kelpSeen * 4) add(found, key, "surfaced kelp", 2);
            if (farms.get() && atLeast(s.cane, 3) >= 12) add(found, key, "sugar cane", 1);
            if (farms.get() && atLeast(s.cactus, 3) >= 12) add(found, key, "cactus", 1);
            if (clusters.get() && s.clusters >= 30) add(found, key, "amethyst clusters", 1);
        });

        if (amethyst.get()) findGeodes(found);

        sus.clear();
        found.values().removeIf(h -> h.score < minScore.get());
        found.forEach((k, h) -> sus.put(k, h.score));

        boolean fresh = false;
        for (Map.Entry<Long, Hit> e : found.entrySet()) {
            if (!alerted.add(e.getKey())) continue;
            fresh = true;
            if (chat.get()) info("Sus chunk at %d, %d, score %d (%s)",
                ChunkPos.getPackedX(e.getKey()) * 16 + 8, ChunkPos.getPackedZ(e.getKey()) * 16 + 8, e.getValue().score, String.join(", ", e.getValue().reasons));
        }
        if (fresh && sound.get()) mc.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 2f, 1.5f);
    }

    private static final class Hit {
        int score;
        final List<String> reasons = new ArrayList<>();
    }

    private static void add(Map<Long, Hit> found, long key, String reason, int weight) {
        Hit hit = found.computeIfAbsent(key, k -> new Hit());
        hit.score += weight;
        hit.reasons.add(reason);
    }

    private static int atLeast(List<Integer> heights, int min) {
        int n = 0;
        for (int h : heights) if (h >= min) n++;
        return n;
    }

    /** Groups budding amethyst into geodes (even across chunk borders), then counts geodes per area. */
    private void findGeodes(Map<Long, Hit> found) {
        Map<BlockPos, List<BlockPos>> grid = new HashMap<>();
        Set<BlockPos> unvisited = new HashSet<>();
        for (ChunkStats s : cache.values()) {
            for (BlockPos p : s.budding) {
                grid.computeIfAbsent(cell(p), c -> new ArrayList<>()).add(p);
                unvisited.add(p);
            }
        }

        Map<Long, Integer> centers = new HashMap<>();
        Deque<BlockPos> stack = new ArrayDeque<>();
        while (!unvisited.isEmpty()) {
            BlockPos first = unvisited.iterator().next();
            unvisited.remove(first);
            stack.push(first);
            long sumX = 0, sumZ = 0;
            int size = 0;

            while (!stack.isEmpty()) {
                BlockPos p = stack.pop();
                sumX += p.getX();
                sumZ += p.getZ();
                size++;
                BlockPos c = cell(p);
                for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
                    for (BlockPos q : grid.getOrDefault(c.add(x, y, z), List.of())) {
                        if (p.getSquaredDistance(q) <= LINK * LINK && unvisited.remove(q)) stack.push(q);
                    }
                }
            }

            int cx = (int) Math.floorDiv(sumX, (long) size) >> 4;
            int cz = (int) Math.floorDiv(sumZ, (long) size) >> 4;
            centers.merge(ChunkPos.toLong(cx, cz), 1, Integer::sum);
        }

        int r = geodeRadius.get();
        for (long key : centers.keySet()) {
            int total = 0;
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                total += centers.getOrDefault(ChunkPos.toLong(ChunkPos.getPackedX(key) + dx, ChunkPos.getPackedZ(key) + dz), 0);
            }
            if (total >= geodeCount.get()) add(found, key, total + " geode(s)", 2);
        }
    }

    private static BlockPos cell(BlockPos p) {
        return new BlockPos(Math.floorDiv(p.getX(), LINK), Math.floorDiv(p.getY(), LINK), Math.floorDiv(p.getZ(), LINK));
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.world == null || mc.player == null || mc.world != world) return;
        double y = height.get();
        double top = mc.world.getTopYInclusive() + 256;
        double r = radius.get();

        for (Map.Entry<Long, Integer> e : sus.entrySet()) {
            double x = ChunkPos.getPackedX(e.getKey()) * 16.0;
            double z = ChunkPos.getPackedZ(e.getKey()) * 16.0;
            Color c = e.getValue() >= 4 ? hotColor.get() : fillColor.get();
            roundedSquare(event, x + 0.25, z + 0.25, x + 15.75, z + 15.75, y, r, c);
            event.renderer.box(x + 7.6, y, z + 7.6, x + 8.4, top, z + 8.4, beamColor.get(), beamColor.get(), ShapeMode.Both, 0);
        }
    }

    /** Non-overlapping pieces, so translucent colors stay even. */
    private static void roundedSquare(Render3DEvent event, double x1, double z1, double x2, double z2, double y, double r, Color c) {
        flat(event, x1, z1 + r, x2, z2 - r, y, c);
        flat(event, x1 + r, z1, x2 - r, z1 + r, y, c);
        flat(event, x1 + r, z2 - r, x2 - r, z2, y, c);
        corner(event, x2 - r, z2 - r, y, r, 0, c);
        corner(event, x1 + r, z2 - r, y, r, 90, c);
        corner(event, x1 + r, z1 + r, y, r, 180, c);
        corner(event, x2 - r, z1 + r, y, r, 270, c);
    }

    private static void flat(Render3DEvent event, double x1, double z1, double x2, double z2, double y, Color c) {
        event.renderer.quad(x1, y, z1, x1, y, z2, x2, y, z2, x2, y, z1, c);
    }

    private static void corner(Render3DEvent event, double cx, double cz, double y, double r, int start, Color c) {
        for (int i = 0; i < 6; i++) {
            double a = Math.toRadians(start + i * 15), b = Math.toRadians(start + (i + 1) * 15);
            event.renderer.quad(cx, y, cz, cx + Math.cos(a) * r, y, cz + Math.sin(a) * r,
                cx + Math.cos(b) * r, y, cz + Math.sin(b) * r, cx, y, cz, c);
        }
    }

    @Override
    public String getInfoString() {
        return Integer.toString(sus.size());
    }
}
