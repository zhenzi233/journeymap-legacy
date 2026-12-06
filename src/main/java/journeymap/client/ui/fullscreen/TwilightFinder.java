/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * [zhenzi] Twilight Forest structure placement, ported from {@code TFFeature}.
 * <p>
 * Two independent halves:
 * <ul>
 * <li><b>Position</b> - {@code TFFeature.getNearestCenterXYZ} hashes the 16x16 chunk region
 * coordinates and never touches the world seed, so the lattice of candidate chunks is identical in
 * every world. Each region holds exactly one feature chunk, at {@code (region*16 + center - 8)}.</li>
 * <li><b>Type</b> - {@code TFFeature.generateFeatureFor1Point7} takes the TF biome at the region
 * centre and, for the ordinary biomes, a {@code Random(seed + rx*25117 + rz*151121).nextInt(16)}.</li>
 * </ul>
 * Four catalog entries are never placed at all: {@code questIsland}, {@code druidGrove},
 * {@code floatRuins} and {@code worldTree} are built with {@code disableStructure()}, and
 * {@code MapGenTFMajorFeature} refuses to start a structure for them.
 * <p>
 * {@code TwilightForestMod.oldMapGen} switches to a different, 256-chunk rule; it is false in this
 * pack (config/TwilightForest.cfg) and this class mirrors the 1.7 path only.
 */
public final class TwilightFinder
{
    /** One feature per 16x16 chunk region. */
    private static final int REGION_CHUNKS = 16;
    private static final String PREFIX = "TWILIGHT_";

    private TwilightFinder()
    {
    }

    /**
     * @return the positions of this kind inside the radius, nearest first; an empty list when there
     * is none, or null when the kind is not a Twilight Forest entry
     */
    public static List<int[]> find(long seed, String kindId, int fromX, int fromZ, int radiusChunks)
    {
        if (!kindId.startsWith(PREFIX))
        {
            return null;
        }

        if (!TwilightBiomeSampler.available())
        {
            // The type depends on the TF biome at every region centre; without the sampler there is
            // nothing honest to show, so the caller reports "sampler unavailable" instead of "none".
            return null;
        }

        String wanted = kindId.substring(PREFIX.length());
        List<int[]> sites = new ArrayList<int[]>();

        int minChunkX = (fromX >> 4) - radiusChunks;
        int maxChunkX = (fromX >> 4) + radiusChunks;
        int minChunkZ = (fromZ >> 4) - radiusChunks;
        int maxChunkZ = (fromZ >> 4) + radiusChunks;
        int minRegionX = ((minChunkX + 8) >> 4) - 1;
        int maxRegionX = ((maxChunkX + 8) >> 4) + 1;
        int minRegionZ = ((minChunkZ + 8) >> 4) - 1;
        int maxRegionZ = ((maxChunkZ + 8) >> 4) + 1;

        for (int regionZ = minRegionZ; regionZ <= maxRegionZ; regionZ++)
        {
            for (int regionX = minRegionX; regionX <= maxRegionX; regionX++)
            {
                int[] centre = centre(regionX, regionZ);
                if (Math.abs(centre[0] - fromX) > radiusChunks * 16
                        || Math.abs(centre[1] - fromZ) > radiusChunks * 16)
                {
                    continue;
                }

                if (!wanted.equals(featureAt(seed, regionX, regionZ)))
                {
                    continue;
                }

                sites.add(centre);
            }
        }

        sortByDistance(sites, fromX, fromZ);
        return sites;
    }

    /**
     * Feature key for a region, or null when the biome sample is unavailable. The return value uses
     * the catalog suffix ({@code LICH_TOWER}, {@code SMALL_HOLLOW_HILL}, ...).
     */
    private static String featureAt(long seed, int regionX, int regionZ)
    {
        int chunkX = regionX * REGION_CHUNKS;
        int chunkZ = regionZ * REGION_CHUNKS;
        String biome = TwilightBiomeSampler.keyAt(chunkX * 16 + 8, chunkZ * 16 + 8);

        int randnum = new Random(seed + (long) chunkX * 25117L + (long) chunkZ * 151121L).nextInt(16);

        // Biome specific features win over the randnum table.
        if ("glacier".equals(biome))
        {
            return "ICE_TOWER";
        }
        if ("snow".equals(biome))
        {
            return "YETI_LAIR";
        }
        if ("lake".equals(biome))
        {
            return "QUEST_ISLAND";
        }
        if ("enchanted".equals(biome))
        {
            return "QUEST_GROVE";
        }
        if ("fireSwamp".equals(biome))
        {
            return "HYDRA_LAIR";
        }
        if ("swamp".equals(biome))
        {
            return "LABYRINTH";
        }
        if ("darkForest".equals(biome))
        {
            return "KNIGHT_STRONGHOLD";
        }
        if ("darkForestCenter".equals(biome))
        {
            return "DARK_TOWER";
        }
        if ("highlandsCenter".equals(biome))
        {
            return "FINAL_CASTLE";
        }
        if ("highlands".equals(biome))
        {
            return "TROLL_LAIR";
        }
        if ("mushrooms".equals(biome))
        {
            return "MUSHROOM_TOWER";
        }

        // Two hard-coded diagonals of the 8-region cycle always hold a lich tower or a naga courtyard.
        int offsetX = Math.abs((chunkX + 64 >> 4) % 8);
        int offsetZ = Math.abs((chunkZ + 64 >> 4) % 8);
        if (offsetX == 4 && (offsetZ == 5 || offsetZ == 3))
        {
            return "LICH_TOWER";
        }
        if ((offsetX == 5 || offsetX == 3) && offsetZ == 4)
        {
            return "NAGA_COURTYARD";
        }

        switch (randnum)
        {
            case 6:
            case 7:
            case 8:
                return "MEDIUM_HOLLOW_HILL";
            case 9:
                return "LARGE_HOLLOW_HILL";
            case 10:
            case 11:
                return "HEDGE_MAZE";
            case 12:
            case 13:
                return "NAGA_COURTYARD";
            case 14:
            case 15:
                return "LICH_TOWER";
            default:
                return "SMALL_HOLLOW_HILL";
        }
    }

    /**
     * {@code TFFeature.getNearestCenterXYZ}: block coordinates of the feature chunk in a region, from
     * a hash of the region coordinates only. Negative regions mirror the centre, as the original does.
     */
    static int[] centre(int regionX, int regionZ)
    {
        long hash = (long) regionX * 3129871L ^ (long) regionZ * 116129781L;
        hash = hash * hash * 42317861L + hash * 7L;

        int num0 = (int) (hash >> 12 & 3L);
        int num1 = (int) (hash >> 15 & 3L);
        int num2 = (int) (hash >> 18 & 3L);
        int num3 = (int) (hash >> 21 & 3L);
        int centerX = 8 + num0 - num1;
        int centerZ = 8 + num2 - num3;

        int chunkX = regionX >= 0 ? regionX * REGION_CHUNKS + centerX - 8
                : regionX * REGION_CHUNKS + (16 - centerX) - 8;
        int chunkZ = regionZ >= 0 ? regionZ * REGION_CHUNKS + centerZ - 8
                : regionZ * REGION_CHUNKS + (16 - centerZ) - 8;

        // StructureTFMajorFeatureStart places the first piece at (chunk << 4) + 8.
        return new int[]{ chunkX * 16 + 8, chunkZ * 16 + 8 };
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
