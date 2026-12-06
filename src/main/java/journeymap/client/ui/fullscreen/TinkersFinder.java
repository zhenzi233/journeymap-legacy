/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * [zhenzi] Tinkers' slime islands.
 * <p>
 * {@code SlimeIslandGen.generate} rolls {@code random.nextInt(PHConstruct.islandRarity) == 0} on the
 * chunk's FML stream and then builds the island from the chunk corner outward, so the roll is pure
 * seed arithmetic. What it cannot give is the rest: the size and the height come from an
 * <b>unseeded</b> {@code new Random()} ({@code xRange = nextInt(13) + 20},
 * {@code y = 50 + surfaceHeight + nextInt(50)}), so the island's extent and altitude are not
 * predictable and the result has to be treated as a chunk level candidate.
 * <p>
 * The pack whitelists dimension 0 for islands ({@code SlimeIslandDimWhitelist = 0},
 * {@code SlimeIslandUseWhitelist = true}) and turns flat worlds off, so overworld only.
 */
public final class TinkersFinder
{
    private static final int DEFAULT_RARITY = 8000;
    /** Islands start at the chunk corner and are 20-32 blocks across, so the middle sits about here. */
    private static final int ISLAND_OFFSET = 13;

    private static boolean rarityProbed;
    private static int rarity = DEFAULT_RARITY;

    private TinkersFinder()
    {
    }

    /**
     * Chunks whose roll succeeds inside the radius, nearest first.
     */
    public static List<int[]> slimeIslands(long seed, int fromX, int fromZ, int radiusChunks)
    {
        int roll = rarity();
        List<int[]> sites = new ArrayList<int[]>();
        if (roll <= 0)
        {
            return sites;
        }

        int minChunkX = (fromX >> 4) - radiusChunks;
        int maxChunkX = (fromX >> 4) + radiusChunks;
        int minChunkZ = (fromZ >> 4) - radiusChunks;
        int maxChunkZ = (fromZ >> 4) + radiusChunks;

        // one reusable Random: a radius 1024 sweep is four million chunks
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

                sites.add(new int[]{ chunkX * 16 + ISLAND_OFFSET, chunkZ * 16 + ISLAND_OFFSET });
            }
        }

        StructureFinder.sortByDistance(sites, fromX, fromZ);
        return sites;
    }

    /** {@code PHConstruct.islandRarity}, so a retextured config keeps working. */
    private static synchronized int rarity()
    {
        if (!rarityProbed)
        {
            rarityProbed = true;
            try
            {
                Class<?> config = Class.forName("tconstruct.util.config.PHConstruct");
                int value = config.getField("islandRarity").getInt(null);
                if (value > 0)
                {
                    rarity = value;
                }
            }
            catch (Throwable ignored)
            {
                // keep the pack default
            }
        }
        return rarity;
    }
}
