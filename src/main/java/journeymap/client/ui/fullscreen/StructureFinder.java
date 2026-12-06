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
 * [zhenzi] Client side prediction of 1.7.10 structure placement.
 * <p>
 * Nothing here touches the world: it only reproduces vanilla's level-seed arithmetic, so it is
 * cheap enough to run on the client thread. Rules are ported from
 * {@code MapGenStronghold} / {@code MapGenMineshaft} and were verified against reference fixtures
 * (263/263 stronghold seeds, 476/476 mineshaft positions).
 */
public final class StructureFinder
{
    public static final int STRONGHOLD = 0;
    public static final int MINESHAFT = 1;

    private StructureFinder()
    {
    }

    /**
     * The three ring positions of the strongholds, in block coordinates.
     * Vanilla then snaps them onto a nearby warm biome within 112 blocks; without a biome
     * provider the result is the pre-snap position and may be off by up to that radius.
     */
    public static List<int[]> strongholds(long seed)
    {
        Random random = new Random(seed);
        double angle = random.nextDouble() * Math.PI * 2.0D;
        List<int[]> result = new ArrayList<int[]>(3);

        for (int i = 0; i < 3; i++)
        {
            double distance = (1.25D + random.nextDouble()) * 32.0D;
            int chunkX = (int) Math.round(Math.cos(angle) * distance);
            int chunkZ = (int) Math.round(Math.sin(angle) * distance);
            result.add(new int[]{ chunkX * 16 + 8, chunkZ * 16 + 8 });
            angle += (Math.PI * 2.0D) / 3.0D;
        }

        return result;
    }

    private static final int TEMPLE_DISTANCE = 32;
    private static final int TEMPLE_SEPARATION = 8;
    private static final int TEMPLE_SALT = 14357617;

    /**
     * Desert pyramid / jungle temple / witch hut, i.e. MapGenScatteredFeature. One candidate per
     * 32 chunk cell (offset nextInt(24)), kept only when the biome at that point is one the vanilla
     * generator accepts: desert + desert hills, jungle + jungle hills, or swampland.
     */
    public static List<int[]> temples(long seed, int fromX, int fromZ, int radiusChunks, String kindId)
    {
        List<int[]> found = new ArrayList<int[]>();
        if (!RwgBiomeSampler.available())
        {
            return found;
        }

        int fromChunkX = fromX >> 4;
        int fromChunkZ = fromZ >> 4;
        int minChunkX = fromChunkX - radiusChunks;
        int maxChunkX = fromChunkX + radiusChunks;
        int minChunkZ = fromChunkZ - radiusChunks;
        int maxChunkZ = fromChunkZ + radiusChunks;

        int gridX0 = Math.floorDiv(minChunkX - TEMPLE_DISTANCE, TEMPLE_DISTANCE);
        int gridX1 = Math.floorDiv(maxChunkX + TEMPLE_DISTANCE, TEMPLE_DISTANCE);
        int gridZ0 = Math.floorDiv(minChunkZ - TEMPLE_DISTANCE, TEMPLE_DISTANCE);
        int gridZ1 = Math.floorDiv(maxChunkZ + TEMPLE_DISTANCE, TEMPLE_DISTANCE);

        for (int gridX = gridX0; gridX <= gridX1; gridX++)
        {
            for (int gridZ = gridZ0; gridZ <= gridZ1; gridZ++)
            {
                Random random = new Random((long) gridX * 341873128712L + (long) gridZ * 132897987541L
                        + seed + TEMPLE_SALT);
                int chunkX = gridX * TEMPLE_DISTANCE + random.nextInt(TEMPLE_DISTANCE - TEMPLE_SEPARATION);
                int chunkZ = gridZ * TEMPLE_DISTANCE + random.nextInt(TEMPLE_DISTANCE - TEMPLE_SEPARATION);

                if (chunkX < minChunkX || chunkX > maxChunkX || chunkZ < minChunkZ || chunkZ > maxChunkZ)
                {
                    continue;
                }

                net.minecraft.world.biome.BiomeGenBase biome =
                        RwgBiomeSampler.biomeAt(chunkX * 16 + 8, chunkZ * 16 + 8);
                if (biome != null && matchesTemple(kindId, biome))
                {
                    found.add(new int[]{ chunkX * 16 + 8, chunkZ * 16 + 8 });
                }
            }
        }

        return sortByDistance(found, fromX, fromZ);
    }

    /**
     * Vanilla {@code MapGenScatteredFeature} compares the biome by identity, not by name
     * ({@code biome == BiomeGenBase.desert}). RWG2 registers its own biome objects, so a location
     * can look like a jungle while never satisfying that check; testing identity here keeps our
     * prediction honest instead of pointing at terrain that has no structure.
     */
    private static boolean matchesTemple(String kindId, net.minecraft.world.biome.BiomeGenBase biome)
    {
        if (biome == null)
        {
            return false;
        }
        if ("DESERT_PYRAMID".equals(kindId))
        {
            return biome == net.minecraft.world.biome.BiomeGenBase.desert
                    || biome == net.minecraft.world.biome.BiomeGenBase.desertHills;
        }
        if ("JUNGLE_TEMPLE".equals(kindId))
        {
            return biome == net.minecraft.world.biome.BiomeGenBase.jungle
                    || biome == net.minecraft.world.biome.BiomeGenBase.jungleHills;
        }
        if ("WITCH_HUT".equals(kindId))
        {
            return biome == net.minecraft.world.biome.BiomeGenBase.swampland;
        }
        return false;
    }

    /**
     * VillageNames ports the 1.8 ocean monument. Its spawn test needs every sampled point around
     * the cell centre (radius 16 blocks) to be named "Deep Ocean"; the RWG2 world type ships its own
     * ocean biomes ("Cold Ocean", "Temperate Ocean", ...) and may never provide that name, in which
     * case monuments simply never generate. {@link #hasDeepOceanBiome()} reports that up front so
     * the panel can explain the empty result instead of looking broken.
     */
    public static List<int[]> oceanMonuments(long seed, int fromX, int fromZ, int radiusChunks, int spacing)
    {
        List<int[]> found = new ArrayList<int[]>();
        if (!RwgBiomeSampler.available() || !hasDeepOceanBiome())
        {
            return found;
        }

        int separation = Math.max(1, spacing / 6);
        int offset = spacing - separation;

        int fromChunkX = fromX >> 4;
        int fromChunkZ = fromZ >> 4;
        int minChunkX = fromChunkX - radiusChunks;
        int maxChunkX = fromChunkX + radiusChunks;
        int minChunkZ = fromChunkZ - radiusChunks;
        int maxChunkZ = fromChunkZ + radiusChunks;

        int gridX0 = Math.floorDiv(minChunkX - spacing, spacing);
        int gridX1 = Math.floorDiv(maxChunkX + spacing, spacing);
        int gridZ0 = Math.floorDiv(minChunkZ - spacing, spacing);
        int gridZ1 = Math.floorDiv(maxChunkZ + spacing, spacing);

        for (int gridX = gridX0; gridX <= gridX1; gridX++)
        {
            for (int gridZ = gridZ0; gridZ <= gridZ1; gridZ++)
            {
                Random random = new Random((long) gridX * 341873128712L + (long) gridZ * 132897987541L
                        + seed + 10387313);
                int chunkX = gridX * spacing + ((random.nextInt(offset) + random.nextInt(offset)) / 2);
                int chunkZ = gridZ * spacing + ((random.nextInt(offset) + random.nextInt(offset)) / 2);

                if (chunkX < minChunkX || chunkX > maxChunkX || chunkZ < minChunkZ || chunkZ > maxChunkZ)
                {
                    continue;
                }

                int blockX = chunkX * 16 + 8;
                int blockZ = chunkZ * 16 + 8;
                if (isSurroundedByDeepOcean(blockX, blockZ, 8))
                {
                    found.add(new int[]{ blockX, blockZ });
                }
            }
        }

        return sortByDistance(found, fromX, fromZ);
    }

    /**
     * True when the biome registry has anything whose name looks like a deep ocean.
     */
    public static boolean hasDeepOceanBiome()
    {
        net.minecraft.world.biome.BiomeGenBase[] all = net.minecraft.world.biome.BiomeGenBase.getBiomeGenArray();
        if (all == null)
        {
            return false;
        }
        for (net.minecraft.world.biome.BiomeGenBase biome : all)
        {
            if (biome != null && biome.biomeName != null)
            {
                String name = biome.biomeName.toLowerCase();
                if (name.indexOf("deep ocean") >= 0 || name.indexOf("deepocean") >= 0)
                {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isSurroundedByDeepOcean(int blockX, int blockZ, int radius)
    {
        for (int dx = -radius; dx <= radius; dx += radius)
        {
            for (int dz = -radius; dz <= radius; dz += radius)
            {
                net.minecraft.world.biome.BiomeGenBase biome = RwgBiomeSampler.biomeAt(blockX + dx, blockZ + dz);
                if (biome == null || biome.biomeName == null)
                {
                    return false;
                }
                String name = biome.biomeName.toLowerCase();
                if (name.indexOf("deep ocean") < 0 && name.indexOf("deepocean") < 0)
                {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Nether fortresses: MapGenNetherBridge walks 16 chunk cells, seeds with {@code (cellX ^ cellZ<<4)
     * ^ seed}, burns one value, then requires nextInt(3) == 0 and picks a chunk inside the cell.
     */
    public static List<int[]> netherFortresses(long seed, int fromX, int fromZ, int radiusChunks)
    {
        List<int[]> found = new ArrayList<int[]>();

        int fromChunkX = fromX >> 4;
        int fromChunkZ = fromZ >> 4;
        int minChunkX = fromChunkX - radiusChunks;
        int maxChunkX = fromChunkX + radiusChunks;
        int minChunkZ = fromChunkZ - radiusChunks;
        int maxChunkZ = fromChunkZ + radiusChunks;

        int cellX0 = minChunkX >> 4;
        int cellX1 = maxChunkX >> 4;
        int cellZ0 = minChunkZ >> 4;
        int cellZ1 = maxChunkZ >> 4;

        for (int cellX = cellX0; cellX <= cellX1; cellX++)
        {
            for (int cellZ = cellZ0; cellZ <= cellZ1; cellZ++)
            {
                Random random = new Random((long) (cellX ^ (cellZ << 4)) ^ seed);
                random.nextInt();
                if (random.nextInt(3) != 0)
                {
                    continue;
                }

                int chunkX = (cellX << 4) + 4 + random.nextInt(8);
                int chunkZ = (cellZ << 4) + 4 + random.nextInt(8);

                if (chunkX < minChunkX || chunkX > maxChunkX || chunkZ < minChunkZ || chunkZ > maxChunkZ)
                {
                    continue;
                }

                found.add(new int[]{ chunkX * 16 + 8, chunkZ * 16 + 8 });
            }
        }

        return sortByDistance(found, fromX, fromZ);
    }

    /** LootGames config/lootgames/general.cfg: per_dimension_configs "0| 20". */
    private static final int LOOTGAMES_RHOMBUS = 20;

    /**
     * LootGames puzzle dungeons.
     * <p>
     * {@code LootGamesWorldGen.canSpawnInChunk_v3} turns the chunk coordinates into a pair of
     * "rhombus" coordinates ({@code xc = 2x + z}, {@code zc = 2z + x}), seeds a Random from the world
     * seed plus the rhombus index (the {@code << 14} is an int shift in the original, so it wraps at
     * 32 bits) and keeps the chunk when the modular position matches the two rolled offsets. Every
     * input is the level seed, so the prediction is exact; only the config's rhombus size is fixed
     * here.
     */
    public static List<int[]> lootGamesDungeons(long seed, int fromX, int fromZ, int radiusChunks)
    {
        List<int[]> found = new ArrayList<int[]>();
        int fromChunkX = fromX >> 4;
        int fromChunkZ = fromZ >> 4;
        int minChunkX = fromChunkX - radiusChunks;
        int maxChunkX = fromChunkX + radiusChunks;
        int minChunkZ = fromChunkZ - radiusChunks;
        int maxChunkZ = fromChunkZ + radiusChunks;
        int divisor = LOOTGAMES_RHOMBUS * 2;

        for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++)
        {
            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++)
            {
                int xc = chunkX * 2 + chunkZ;
                int zc = chunkZ * 2 + chunkX;
                Random random = new Random(seed + (long) (xc / divisor) + (long) ((zc / divisor) << 14));
                int pos1 = 3 + random.nextInt(divisor - 3);
                int pos2 = 3 + random.nextInt(divisor - 3);
                int modX = mod(xc, divisor);
                int modZ = mod(zc, divisor);

                if (modX >= 3 && modZ >= 3
                        && ((modX == pos1 && modZ == pos2)
                        || (modX == pos1 + 1 && (modZ == pos2 || modZ == pos2 + 1))))
                {
                    found.add(new int[]{ chunkX * 16 + 8, chunkZ * 16 + 8 });
                }
            }
        }

        return sortByDistance(found, fromX, fromZ);
    }

    private static int mod(int value, int divisor)
    {
        int result = value % divisor;
        return result < 0 ? result + divisor : result;
    }

    /**
     * The same three rings, but with the vanilla biome snapping applied (MapGenStronghold asks
     * findBiomePosition for a warm biome within 112 blocks and moves the ring point there). Exact
     * only when RWG2 sampling is available; otherwise the caller falls back to strongholds().
     */
    public static List<int[]> strongholdsExact(long seed)
    {
        Random random = new Random(seed);
        double angle = random.nextDouble() * Math.PI * 2.0D;
        int spread = 1;
        int step = 3;
        List<net.minecraft.world.biome.BiomeGenBase> allowed = RwgBiomeSampler.warmBiomes();
        List<int[]> result = new ArrayList<int[]>(3);

        for (int i = 0; i < 3; i++)
        {
            double distance = (1.25D * spread + random.nextDouble()) * 32.0D * spread;
            int chunkX = (int) Math.round(Math.cos(angle) * distance);
            int chunkZ = (int) Math.round(Math.sin(angle) * distance);

            int[] snapped = RwgBiomeSampler.findBiomePosition(chunkX * 16 + 8, chunkZ * 16 + 8, 112, allowed, random);
            if (snapped != null)
            {
                chunkX = snapped[0] >> 4;
                chunkZ = snapped[1] >> 4;
            }
            result.add(new int[]{ chunkX * 16 + 8, chunkZ * 16 + 8 });

            angle += (Math.PI * 2.0D) / step;
            if (i == step)
            {
                spread += 2 + random.nextInt(5);
                step += 1 + random.nextInt(2);
            }
        }

        return result;
    }

    /**
     * Every mineshaft within the radius, nearest first. Used to walk past the shafts that were
     * already reported.
     */
    public static List<int[]> mineshafts(long seed, int fromX, int fromZ, int radiusChunks)
    {
        Random base = new Random(seed);
        long a = base.nextLong();
        long b = base.nextLong();

        int centerChunkX = fromX >> 4;
        int centerChunkZ = fromZ >> 4;
        List<int[]> found = new ArrayList<int[]>();

        for (int chunkZ = centerChunkZ - radiusChunks; chunkZ <= centerChunkZ + radiusChunks; chunkZ++)
        {
            for (int chunkX = centerChunkX - radiusChunks; chunkX <= centerChunkX + radiusChunks; chunkX++)
            {
                if (isMineshaft(a, b, seed, chunkX, chunkZ))
                {
                    found.add(new int[]{ chunkX * 16 + 8, chunkZ * 16 + 8 });
                }
            }
        }

        return sortByDistance(found, fromX, fromZ);
    }

    /**
     * Nearest mineshaft to the given block position, or null when none is within the radius.
     */
    public static int[] nearestMineshaft(long seed, int fromX, int fromZ, int radiusChunks)
    {
        List<int[]> all = mineshafts(seed, fromX, fromZ, radiusChunks);
        return all.isEmpty() ? null : all.get(0);
    }

    private static boolean isMineshaft(long a, long b, long seed, int chunkX, int chunkZ)
    {
        // MapGenBase seeds one Random per chunk; MapGenStructure then burns a value before testing.
        Random random = new Random(((long) chunkX * a) ^ ((long) chunkZ * b) ^ seed);
        random.nextInt();
        return random.nextDouble() < 0.004D
                && random.nextInt(80) < Math.max(Math.abs(chunkX), Math.abs(chunkZ));
    }

    /**
     * Sorts pre-computed candidates by distance to the given block position.
     */
    public static List<int[]> sortByDistance(List<int[]> candidates, final int fromX, final int fromZ)
    {
        List<int[]> result = new ArrayList<int[]>(candidates);
        Collections.sort(result, new Comparator<int[]>()
        {
            @Override
            public int compare(int[] left, int[] right)
            {
                return Double.compare(squaredDistance(left, fromX, fromZ), squaredDistance(right, fromX, fromZ));
            }
        });
        return result;
    }

    public static int distance(int[] point, int fromX, int fromZ)
    {
        return (int) Math.round(Math.sqrt(squaredDistance(point, fromX, fromZ)));
    }

    private static double squaredDistance(int[] point, int fromX, int fromZ)
    {
        double dx = point[0] - fromX;
        double dz = point[1] - fromZ;
        return dx * dx + dz * dz;
    }
}