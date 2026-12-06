/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * [zhenzi] Automagy's Nether spires.
 * <p>
 * {@code AutomagyWorldGenerator.generate} rolls {@code nextInt(netherSpireChance) == 0} in dimension
 * -1 and then picks {@code x = chunkX * 16 + nextInt(16 - 10)} (same for z). Those three draws are the
 * only seed driven part: {@code getYAboveLavaPool} then needs a 10x10 area of three consecutive lava
 * layers with a clear 30 block column above it, which is terrain. So the spire is only ever a
 * candidate - the pack ships 1 in 140 chunks, a good number of which have no lava lake at all.
 */
public final class AutomagyFinder
{
    private static final int DEFAULT_CHANCE = 140;
    /** {@code areaWidth} in {@code tryGenerateNetherSpire}: the 10x10 footprint of the lava check. */
    private static final int AREA_WIDTH = 10;
    /** The build itself is centred on x+4, z+4: the obsidian ring, the spawner and the chest column. */
    private static final int CENTRE = 4;

    private static boolean chanceProbed;
    private static int chance = DEFAULT_CHANCE;

    private AutomagyFinder()
    {
    }

    /**
     * Chunk rolls that succeed inside the radius, nearest first, as the block position of the spire
     * centre. Y is not part of the answer: it sits above whatever lava lake passed the check.
     */
    public static List<int[]> netherSpires(long seed, int fromX, int fromZ, int radiusChunks)
    {
        int roll = chance();
        List<int[]> sites = new ArrayList<int[]>();
        if (roll <= 0)
        {
            return sites;
        }

        int minChunkX = (fromX >> 4) - radiusChunks;
        int maxChunkX = (fromX >> 4) + radiusChunks;
        int minChunkZ = (fromZ >> 4) - radiusChunks;
        int maxChunkZ = (fromZ >> 4) + radiusChunks;

        Random random = new Random(0L);
        for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++)
        {
            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++)
            {
                random.setSeed(ChunkSeedRandom.chunkSeed(seed, chunkX, chunkZ));
                if (random.nextInt(roll) != 0)
                {
                    continue;
                }

                int x = chunkX * 16 + random.nextInt(16 - AREA_WIDTH);
                int z = chunkZ * 16 + random.nextInt(16 - AREA_WIDTH);
                sites.add(new int[]{ x + CENTRE, z + CENTRE });
            }
        }

        StructureFinder.sortByDistance(sites, fromX, fromZ);
        return sites;
    }

    /** {@code AutomagyConfig.netherSpireChance}; 0 disables the structure outright. */
    private static synchronized int chance()
    {
        if (!chanceProbed)
        {
            chanceProbed = true;
            try
            {
                Class<?> config = Class.forName("tuhljin.automagy.lib.AutomagyConfig");
                chance = config.getField("netherSpireChance").getInt(null);
            }
            catch (Throwable ignored)
            {
                chance = DEFAULT_CHANCE;
            }
        }
        return chance;
    }
}
