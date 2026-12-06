/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import net.minecraft.world.biome.BiomeGenBase;
import net.minecraftforge.common.BiomeDictionary;
import net.minecraftforge.common.BiomeDictionary.Type;

/**
 * [zhenzi] Roguelike Dungeons placement, ported from the 1.6.6-GTNH fork.
 * <p>
 * Two steps, both seed driven:
 * <ol>
 * <li>{@code Dungeon.canSpawnInChunk} keeps one candidate chunk per {@code max} chunk cell, seeded
 * with {@code m * 341873128712 + n * 132897987541 + worldSeed + 10387312}. That part is exact.</li>
 * <li>{@code Dungeon.spawnInChunk} then scatters: up to 50 tries of
 * {@code origin + (cos,sin) * (40..100)}, the first one whose biome is not RIVER/BEACH/MUSHROOM/OCEAN
 * <b>and</b> whose terrain passes a 9x9 sanity check wins.</li>
 * </ol>
 * <p>
 * The scatter random is worth spelling out: FML's {@code GameRegistry.generateWorld} calls
 * {@code fmlRandom.setSeed(chunkSeed)} <b>before every</b> {@code IWorldGenerator}, with
 * {@code xSeed = new Random(worldSeed).nextLong() >> 3} and
 * {@code chunkSeed = (xSeed * chunkX + zSeed * chunkZ) ^ worldSeed}. So each generator starts from a
 * pristine stream and the scatter is reproducible - the only unknown left is the terrain test, which
 * needs loaded blocks. This class therefore reports the first biome valid attempt, which is what the
 * game picks whenever the ground cooperates.
 */
public final class RoguelikeFinder
{
    private static final String CONFIG_CLASS = "greymerk.roguelike.config.RogueConfig";
    private static final String PREFIX = "ROGUELIKE_DUNGEON";
    private static final long ORIGIN_SALT = 10387312L;

    /** Default of the 1.6.6 config; the pack ships 16 as well. */
    private static final int DEFAULT_FREQUENCY = 16;
    private static final int SCATTER_MIN = 40;
    private static final int SCATTER_MAX = 100;
    private static final int ATTEMPTS = 50;

    private static boolean configProbed;
    private static Method configGetInt;
    private static Object configFrequency;

    private RoguelikeFinder()
    {
    }

    /**
     * @return candidate positions nearest first, or null when this is not a Roguelike kind or the
     * biome sampler is unavailable
     */
    public static List<int[]> find(long seed, String kindId, int fromX, int fromZ, int radiusChunks)
    {
        if (!kindId.startsWith(PREFIX))
        {
            return null;
        }

        if (!RwgBiomeSampler.available())
        {
            return null;
        }

        String subtype = kindId.length() > PREFIX.length() ? kindId.substring(PREFIX.length() + 1) : "";
        int frequency = frequency();
        int min = Math.max(2, 8 * frequency / 10);
        int max = Math.max(8, 32 * frequency / 10);
        int span = max - min;

        List<int[]> sites = new ArrayList<int[]>();
        int minChunkX = (fromX >> 4) - radiusChunks;
        int maxChunkX = (fromX >> 4) + radiusChunks;
        int minChunkZ = (fromZ >> 4) - radiusChunks;
        int maxChunkZ = (fromZ >> 4) + radiusChunks;
        int minCellX = cellIndex(minChunkX, max) - 1;
        int maxCellX = cellIndex(maxChunkX, max) + 1;
        int minCellZ = cellIndex(minChunkZ, max) - 1;
        int maxCellZ = cellIndex(maxChunkZ, max) + 1;

        for (int cellZ = minCellZ; cellZ <= maxCellZ; cellZ++)
        {
            for (int cellX = minCellX; cellX <= maxCellX; cellX++)
            {
                Random originRandom = new Random((long) cellX * 341873128712L + (long) cellZ * 132897987541L
                        + seed + ORIGIN_SALT);
                int chunkX = cellX * max + originRandom.nextInt(span);
                int chunkZ = cellZ * max + originRandom.nextInt(span);

                int[] site = scatter(seed, chunkX, chunkZ, subtype);
                if (site == null)
                {
                    continue;
                }

                if (Math.abs(site[0] - fromX) > radiusChunks * 16 || Math.abs(site[1] - fromZ) > radiusChunks * 16)
                {
                    continue;
                }

                sites.add(site);
            }
        }

        sortByDistance(sites, fromX, fromZ);
        return sites;
    }

    /**
     * Walks the 50 scatter attempts with the chunk's FML random and returns the first position the
     * mod would accept on biome grounds (and whose biome matches the requested subtype).
     */
    private static int[] scatter(long seed, int chunkX, int chunkZ, String subtype)
    {
        int originX = chunkX * 16 + 4;
        int originZ = chunkZ * 16 + 4;
        Random random = chunkRandom(seed, chunkX, chunkZ);

        for (int attempt = 0; attempt < ATTEMPTS; attempt++)
        {
            int distance = SCATTER_MIN + random.nextInt(SCATTER_MAX - SCATTER_MIN);
            double angle = random.nextDouble() * 2.0D * Math.PI;
            int x = originX + (int) (Math.cos(angle) * (double) distance);
            int z = originZ + (int) (Math.sin(angle) * (double) distance);

            BiomeGenBase biome = RwgBiomeSampler.biomeAt(x, z);
            if (biome == null)
            {
                return null;
            }

            if (isInvalidBiome(biome))
            {
                continue;
            }

            return matches(subtype, biome) ? new int[]{ x, z } : null;
        }

        return null;
    }

    /** {@code GameRegistry.generateWorld}: a fresh stream per generator, seeded from the chunk. */
    private static Random chunkRandom(long seed, int chunkX, int chunkZ)
    {
        Random seeder = new Random(seed);
        long xSeed = seeder.nextLong() >> 3;
        long zSeed = seeder.nextLong() >> 3;
        return new Random((xSeed * (long) chunkX + zSeed * (long) chunkZ) ^ seed);
    }

    /** The four types {@code Dungeon.validLocation} rejects out of hand. */
    private static boolean isInvalidBiome(BiomeGenBase biome)
    {
        return BiomeDictionary.isBiomeOfType(biome, Type.RIVER)
                || BiomeDictionary.isBiomeOfType(biome, Type.BEACH)
                || BiomeDictionary.isBiomeOfType(biome, Type.MUSHROOM)
                || BiomeDictionary.isBiomeOfType(biome, Type.OCEAN);
    }

    /**
     * Which settings file would claim this position: the criteria in
     * {@code config/roguelike_dungeons/settings/dungeon_*.json} compare BiomeDictionary types (and,
     * for the ice one, the biome name).
     */
    private static boolean matches(String subtype, BiomeGenBase biome)
    {
        if (subtype.length() == 0)
        {
            return true;
        }

        if ("DESERT".equals(subtype))
        {
            return BiomeDictionary.isBiomeOfType(biome, Type.SANDY);
        }
        if ("FOREST".equals(subtype))
        {
            return BiomeDictionary.isBiomeOfType(biome, Type.FOREST);
        }
        if ("ICE".equals(subtype))
        {
            return BiomeDictionary.isBiomeOfType(biome, Type.SNOWY) || "Tundra".equals(biome.biomeName);
        }
        if ("JUNGLE".equals(subtype))
        {
            return BiomeDictionary.isBiomeOfType(biome, Type.JUNGLE);
        }
        if ("MESA".equals(subtype))
        {
            return BiomeDictionary.isBiomeOfType(biome, Type.MESA) || BiomeDictionary.isBiomeOfType(biome, Type.OCEAN);
        }
        if ("MOUNTAIN".equals(subtype))
        {
            return BiomeDictionary.isBiomeOfType(biome, Type.MOUNTAIN) || BiomeDictionary.isBiomeOfType(biome, Type.HILLS);
        }
        if ("PLAINS".equals(subtype))
        {
            return BiomeDictionary.isBiomeOfType(biome, Type.PLAINS);
        }
        if ("SWAMP".equals(subtype))
        {
            return BiomeDictionary.isBiomeOfType(biome, Type.SWAMP) || BiomeDictionary.isBiomeOfType(biome, Type.RIVER);
        }

        return false;
    }

    /** Chunk to cell, matching the mod: negative chunks shift back by one cell before dividing. */
    private static int cellIndex(int chunk, int max)
    {
        int shifted = chunk < 0 ? chunk - (max - 1) : chunk;
        return shifted / max;
    }

    /** {@code spawnFrequency} from RogueConfig, so a tweaked config keeps working. */
    private static synchronized int frequency()
    {
        if (!configProbed)
        {
            configProbed = true;
            try
            {
                Class<?> config = Class.forName(CONFIG_CLASS);
                configFrequency = config.getField("SPAWNFREQUENCY").get(null);
                configGetInt = config.getMethod("getInt", config);
            }
            catch (Throwable t)
            {
                configGetInt = null;
            }
        }

        if (configGetInt != null)
        {
            try
            {
                return ((Integer) configGetInt.invoke(null, configFrequency)).intValue();
            }
            catch (Throwable ignored)
            {
                // fall through to the default
            }
        }

        return DEFAULT_FREQUENCY;
    }

    private static void sortByDistance(List<int[]> sites, final int fromX, final int fromZ)
    {
        Collections.sort(sites, new Comparator<int[]>()
        {
            @Override
            public int compare(int[] left, int[] right)
            {
                return Long.compare(distance(left, fromX, fromZ), distance(right, fromX, fromZ));
            }
        });
    }

    private static long distance(int[] site, int fromX, int fromZ)
    {
        long dx = site[0] - fromX;
        long dz = site[1] - fromZ;
        return dx * dx + dz * dz;
    }
}
