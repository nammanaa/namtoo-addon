package dev.suschunk;

import net.minecraft.block.BeehiveBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayList;
import java.util.List;

/** Raw measurements of one chunk. Thresholds are applied later, so changing a setting needs no rescan. */
final class ChunkStats {
    final List<Integer> vines = new ArrayList<>();
    final List<Integer> kelp = new ArrayList<>();
    final List<Integer> bamboo = new ArrayList<>();
    final List<Integer> dripstone = new ArrayList<>();
    final List<Integer> cane = new ArrayList<>();
    final List<Integer> cactus = new ArrayList<>();
    int kelpSeen, kelpSurfaced, clusters;
    final int[] hives = new int[6]; // count per honey level 0..5
    final List<BlockPos> budding = new ArrayList<>();

    private enum Kind { NONE, VINE, KELP, BAMBOO, HIVE, BUDDING, CLUSTER, CANE, CACTUS, DRIPSTONE }

    private static Kind kind(BlockState state) {
        Block b = state.getBlock();
        if (b == Blocks.VINE || b == Blocks.CAVE_VINES || b == Blocks.CAVE_VINES_PLANT) return Kind.VINE;
        if (b == Blocks.KELP || b == Blocks.KELP_PLANT) return Kind.KELP;
        if (b == Blocks.BAMBOO) return Kind.BAMBOO;
        if (b == Blocks.BEEHIVE || b == Blocks.BEE_NEST) return Kind.HIVE;
        if (b == Blocks.BUDDING_AMETHYST) return Kind.BUDDING;
        if (b == Blocks.AMETHYST_CLUSTER) return Kind.CLUSTER;
        if (b == Blocks.SUGAR_CANE) return Kind.CANE;
        if (b == Blocks.CACTUS) return Kind.CACTUS;
        if (b == Blocks.POINTED_DRIPSTONE) return Kind.DRIPSTONE;
        return Kind.NONE;
    }

    static ChunkStats scan(WorldChunk chunk) {
        ChunkStats stats = new ChunkStats();
        ChunkSection[] sections = chunk.getSectionArray();
        BlockPos.Mutable pos = new BlockPos.Mutable();

        for (int i = 0; i < sections.length; i++) {
            ChunkSection section = sections[i];
            if (section.isEmpty() || !section.hasAny(s -> kind(s) != Kind.NONE)) continue;
            int baseY = chunk.getBottomY() + i * 16;

            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        BlockState state = section.getBlockState(x, y, z);
                        Kind kind = kind(state);
                        if (kind == Kind.NONE) continue;

                        pos.set(chunk.getPos().getStartX() + x, baseY + y, chunk.getPos().getStartZ() + z);
                        switch (kind) {
                            case HIVE -> stats.hives[state.get(BeehiveBlock.HONEY_LEVEL)]++;
                            case BUDDING -> stats.budding.add(pos.toImmutable());
                            case VINE -> addColumn(chunk, pos, kind, stats.vines);
                            case KELP -> {
                                int h = addColumn(chunk, pos, kind, stats.kelp);
                                if (h >= 8) {
                                    stats.kelpSeen++;
                                    if (pos.getY() + h - 1 >= 61) stats.kelpSurfaced++;
                                }
                            }
                            case CLUSTER -> stats.clusters++;
                            case DRIPSTONE -> addColumn(chunk, pos, kind, stats.dripstone);
                            case CANE -> addColumn(chunk, pos, kind, stats.cane);
                            case CACTUS -> addColumn(chunk, pos, kind, stats.cactus);
                            case BAMBOO -> addColumn(chunk, pos, kind, stats.bamboo);
                            default -> {}
                        }
                    }
                }
            }
        }
        return stats;
    }

    /** Records a column's height once, starting from its lowest block. */
    private static int addColumn(WorldChunk chunk, BlockPos.Mutable start, Kind kind, List<Integer> out) {
        BlockPos.Mutable p = new BlockPos.Mutable(start.getX(), start.getY() - 1, start.getZ());
        if (p.getY() >= chunk.getBottomY() && kind(chunk.getBlockState(p)) == kind) return 0;

        int height = 1;
        p.setY(start.getY() + 1);
        while (p.getY() <= chunk.getTopYInclusive() && kind(chunk.getBlockState(p)) == kind) {
            height++;
            p.setY(p.getY() + 1);
        }
        out.add(height);
        return height;
    }
}
