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
 * [zhenzi] The two Galacticraft placements that are plain per-chunk arithmetic.
 * <p>
 * <b>Moon village</b> ({@code MapGenVillageMoon}): for every chunk,
 * {@code ax = cx < 0 ? cx - 31 : cx} (same for z), then
 * {@code Random(ax*341873128712 + az*132897987541 + seed + 10387312)} and the chunk hosts the village
 * when {@code cx == (ax/32)*32 + nextInt(24)} and the same in z. One in 1024 chunks, no biome or
 * terrain test - GC deleted the vanilla {@code areBiomesViable} call. The well itself sits at
 * {@code chunk*16 + 2}, so the chunk centre is within a few blocks.
 * <p>
 * <b>Mars cavern</b> ({@code MapGenCavernMars}): {@code a} and {@code b} are the first two longs of
 * {@code Random(seed)}, then a chunk hosts a cavern when
 * {@code Random(cx*a ^ cz*b ^ seed).nextInt(100) == 0}; the cavern heart is
 * {@code cx*16 + nextInt(16)}, y = 25, {@code cz*16 + nextInt(16)}. The cave itself is a 40 block
 * wide tube around that point.
 */
public final class MoonMarsFinder
{
    private static final long MOON_VILLAGE_SALT = 10387312L;
    private static final int MARS_CAVERN_Y = 25;

    private MoonMarsFinder()
    {
    }

    /** @return {x, z, y} triples, nearest first, empty when the kind is not one of ours */
    public static List<int[]> find(long seed, String kindId, int fromX, int fromZ, int radiusChunks)
    {
        List<int[]> sites;
        if ("MOON_VILLAGE".equals(kindId))
        {
            sites = moonVillages(seed, fromX, fromZ, radiusChunks);
        }
        else if ("MARS_CAVERN".equals(kindId))
        {
            sites = marsCaverns(seed, fromX, fromZ, radiusChunks);
        }
        else
        {
            sites = new ArrayList<int[]>();
        }

        sortByDistance(sites, fromX, fromZ);
        return sites;
    }

    static List<int[]> moonVillages(long seed, int fromX, int fromZ, int radiusChunks)
    {
        List<int[]> sites = new ArrayList<int[]>();
        int minChunkX = (fromX >> 4) - radiusChunks;
        int maxChunkX = (fromX >> 4) + radiusChunks;
        int minChunkZ = (fromZ >> 4) - radiusChunks;
        int maxChunkZ = (fromZ >> 4) + radiusChunks;

        for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++)
        {
            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++)
            {
                int ax = chunkX < 0 ? chunkX - 31 : chunkX;
                int az = chunkZ < 0 ? chunkZ - 31 : chunkZ;
                Random random = new Random((long) ax * 341873128712L + (long) az * 132897987541L
                        + seed + MOON_VILLAGE_SALT);
                int baseX = (ax / 32) * 32;
                int baseZ = (az / 32) * 32;
                if (chunkX == baseX + random.nextInt(24) && chunkZ == baseZ + random.nextInt(24))
                {
                    sites.add(new int[]{ chunkX * 16 + 8, chunkZ * 16 + 8, 64 });
                }
            }
        }

        return sites;
    }

    static List<int[]> marsCaverns(long seed, int fromX, int fromZ, int radiusChunks)
    {
        Random seeder = new Random(seed);
        long a = seeder.nextLong();
        long b = seeder.nextLong();

        List<int[]> sites = new ArrayList<int[]>();
        int minChunkX = (fromX >> 4) - radiusChunks;
        int maxChunkX = (fromX >> 4) + radiusChunks;
        int minChunkZ = (fromZ >> 4) - radiusChunks;
        int maxChunkZ = (fromZ >> 4) + radiusChunks;

        for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++)
        {
            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++)
            {
                long key = ((long) chunkX * a) ^ ((long) chunkZ * b) ^ seed;
                Random random = new Random(key);
                if (random.nextInt(100) != 0)
                {
                    continue;
                }
                int x = chunkX * 16 + random.nextInt(16);
                int z = chunkZ * 16 + random.nextInt(16);
                sites.add(new int[]{ x, z, MARS_CAVERN_Y });
            }
        }

        return sites;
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
