/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import journeymap.common.Journeymap;

/**
 * [zhenzi] GalacticGreg ore asteroids in The End.
 * <p>
 * GalacticGreg (shipped inside the GregTech jar) places one asteroid per chunk with probability
 * {@code nextInt(100) < EndAsteroidProbability}, seeded from
 * {@code seed + chunkX*341873128712 + chunkZ*132897987541 + dimId + 588283}. Everything the position
 * depends on is a plain number, so the whole thing is predictable client side; the only part that is
 * not arithmetic is the ore layer table, which is GregTech's runtime registry. Rather than shipping a
 * copy of it (which drifts whenever the pack changes a weight), this class reads the registry through
 * reflection once and caches the filtered per-stone-category tables.
 * <p>
 * The three things that suppress an asteroid are reproduced here as well: the 16 chunk radius around
 * the origin, a 7 chunk ring around every Hardcore Ender Expansion island, and the chaos island
 * exclusion radius. The first two are seed only; the chaos centre comes from Draconic Evolution's own
 * locator so a config change follows.
 */
public final class EndAsteroidFinder
{
    private static final int END_DIMENSION = 1;
    private static final long OFFSET = 588283L;
    private static final String END_ASTEROID_DIM_NAME = "EndAsteroid";
    private static final int HEE_RANGE = 7;

    private static boolean probed;
    private static String unavailable;

    // reflective handles into galacticgreg / gregtech
    private static Object endDef;
    private static Method mDimensionName;
    private static Method mAsteroidMaterials;
    private static Method mCategory;
    private static Method mLayerName;
    private static Method mLayerWeight;
    private static Method mLayerStoneSpecific;
    private static Method mLayerCanDim;
    private static Method mLayerCanStone;

    private static List<Object> stones = new ArrayList<Object>();
    private static final Map<Object, LayerTable> veinTables = new HashMap<Object, LayerTable>();
    private static final Map<Object, LayerTable> smallTables = new HashMap<Object, LayerTable>();
    private static int probability = 4;
    private static int minY = 50;
    private static int maxY = 100;
    private static int minSize = 5;
    private static int maxSize = 15;

    private static Method mNearestChaosIsland;
    private static Field fChaosX;
    private static Field fChaosZ;
    private static Object galacticConfig;
    private static Field fChaosRadius;
    private static boolean chaosProbed;

    private static final long[] ISLAND_EMPTY = new long[]{ Long.MIN_VALUE, Long.MIN_VALUE };
    private static final Map<Long, long[]> islandCache = new HashMap<Long, long[]>();

    private EndAsteroidFinder()
    {
    }

    /** A weight table in registry order, exactly like {@code WorldgenQuery.findRandomWithWeight}. */
    private static final class LayerTable
    {
        final String[] names;
        final int[] cumulative;
        final int total;

        LayerTable(String[] names, int[] cumulative, int total)
        {
            this.names = names;
            this.cumulative = cumulative;
            this.total = total;
        }
    }

    public static boolean available()
    {
        probe();
        return unavailable == null;
    }

    public static String unavailableReason()
    {
        probe();
        return unavailable;
    }

    private static synchronized void probe()
    {
        if (probed)
        {
            return;
        }

        probed = true;

        try
        {
            Class<?> dimensionDef = Class.forName("galacticgreg.api.enums.DimensionDef");
            Object endAsteroids = dimensionDef.getField("EndAsteroids").get(null);
            endDef = endAsteroids.getClass().getField("modDimensionDef").get(endAsteroids);

            Class<?> modDefClass = Class.forName("galacticgreg.api.ModDimensionDef");
            mDimensionName = modDefClass.getMethod("getDimensionName");
            mAsteroidMaterials = modDefClass.getMethod("getAsteroidMaterials");

            Class<?> stoneType = Class.forName("gregtech.api.interfaces.IStoneType");
            mCategory = stoneType.getMethod("getCategory");

            Class<?> layer = Class.forName("gregtech.common.worldgen.IWorldgenLayer");
            mLayerName = layer.getMethod("getName");
            mLayerWeight = layer.getMethod("getWeight");
            mLayerStoneSpecific = layer.getMethod("isStoneSpecific");
            mLayerCanDim = layer.getMethod("canGenerateIn", String.class);
            mLayerCanStone = layer.getMethod("canGenerateIn", Class.forName("gregtech.api.interfaces.IStoneCategory"));

            String dimensionName = (String) mDimensionName.invoke(endDef);
            if (!END_ASTEROID_DIM_NAME.equals(dimensionName))
            {
                throw new IllegalStateException("unexpected asteroid dimension name " + dimensionName);
            }

            @SuppressWarnings("unchecked")
            List<Object> materials = (List<Object>) mAsteroidMaterials.invoke(endDef);
            stones = new ArrayList<Object>(materials);
            if (stones.isEmpty())
            {
                throw new IllegalStateException("no asteroid stone types registered for the end");
            }

            for (Object stone : stones)
            {
                Object category = mCategory.invoke(stone);
                if (!veinTables.containsKey(category))
                {
                    veinTables.put(category, buildTable("gregtech.common.WorldgenGTOreLayer", category));
                    smallTables.put(category, buildTable("gregtech.common.WorldgenGTOreSmallPieces", category));
                }
            }

            Object config = Class.forName("galacticgreg.dynconfig.DynamicDimensionConfig")
                    .getMethod("getAsteroidConfig", modDefClass).invoke(null, endDef);
            if (config == null)
            {
                throw new IllegalStateException("no asteroid config for the end");
            }

            Class<?> configClass = config.getClass();
            probability = configClass.getField("Probability").getInt(config);
            minY = configClass.getField("AsteroidMinY").getInt(config);
            maxY = configClass.getField("AsteroidMaxY").getInt(config);
            minSize = configClass.getField("MinSize").getInt(config);
            maxSize = configClass.getField("MaxSize").getInt(config);
            Boolean enabled = configClass.getField("Enabled").getBoolean(config);
            if (!enabled.booleanValue())
            {
                throw new IllegalStateException("end asteroids are disabled in the config");
            }

            for (Object table : veinTables.values())
            {
                Journeymap.getLogger().info("[zhenzi] end asteroid veins (p={} y={}..{} size={}..{}): {}",
                        probability, minY, maxY, minSize, maxSize,
                        java.util.Arrays.toString(((LayerTable) table).names));
                break;
            }
        }
        catch (Throwable t)
        {
            unavailable = t.toString();
            endDef = null;
            stones = new ArrayList<Object>();
            veinTables.clear();
            smallTables.clear();
        }
    }

    private static LayerTable buildTable(String listClassName, Object category) throws Exception
    {
        @SuppressWarnings("unchecked")
        List<Object> layers = (List<Object>) Class.forName(listClassName).getField("sList").get(null);
        List<String> names = new ArrayList<String>();
        List<Integer> weights = new ArrayList<Integer>();

        for (Object layer : layers)
        {
            if (!Boolean.TRUE.equals(mLayerStoneSpecific.invoke(layer)))
            {
                continue;
            }
            if (!Boolean.TRUE.equals(mLayerCanDim.invoke(layer, END_ASTEROID_DIM_NAME)))
            {
                continue;
            }
            if (!Boolean.TRUE.equals(mLayerCanStone.invoke(layer, category)))
            {
                continue;
            }
            String name = (String) mLayerName.invoke(layer);
            Integer weight = (Integer) mLayerWeight.invoke(layer);
            if (name == null || weight == null || weight.intValue() <= 0)
            {
                continue;
            }
            names.add(name);
            weights.add(weight);
        }

        int[] cumulative = new int[weights.size()];
        int total = 0;
        for (int i = 0; i < weights.size(); i++)
        {
            total += weights.get(i).intValue();
            cumulative[i] = total;
        }

        return new LayerTable(names.toArray(new String[names.size()]), cumulative, total);
    }

    /**
     * @return every asteroid of the requested kind inside the radius, nearest first, or null when the
     * reflection bridge is unavailable (the caller turns that into a chat line)
     */
    public static List<int[]> find(long seed, String kindId, int fromX, int fromZ, int radiusChunks)
    {
        probe();
        if (unavailable != null)
        {
            return null;
        }

        int minChunkX = (fromX >> 4) - radiusChunks;
        int maxChunkX = (fromX >> 4) + radiusChunks;
        int minChunkZ = (fromZ >> 4) - radiusChunks;
        int maxChunkZ = (fromZ >> 4) + radiusChunks;

        List<int[]> sites = new ArrayList<int[]>();
        Random islandRandom = new Random();
        islandCache.clear();

        for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++)
        {
            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++)
            {
                if (!generatesHere(seed, chunkX, chunkZ, islandRandom))
                {
                    continue;
                }

                long key = seed + (long) chunkX * 341873128712L + (long) chunkZ * 132897987541L
                        + END_DIMENSION + OFFSET;
                XstrRng rng = new XstrRng(key);
                if (rng.nextInt(100) >= probability)
                {
                    continue;
                }

                XstrRng stream = new XstrRng(key);
                int stoneIndex = stones.size() <= 1 ? 0 : new XstrRng(key).nextInt(stones.size());
                Object stone = stones.get(stoneIndex);
                Object category = mCategoryUnchecked(stone);
                boolean small = stream.nextInt(5) == 0;
                LayerTable table = (small ? smallTables : veinTables).get(category);
                if (table == null || table.total <= 0)
                {
                    continue;
                }

                int roll = new XstrRng(stream.seed()).nextInt(table.total);
                int index = 0;
                while (index < table.cumulative.length - 1 && roll >= table.cumulative[index])
                {
                    index++;
                }

                if (!kindId.equals(kindOfOre(table.names[index])))
                {
                    continue;
                }

                int x = chunkX * 16 + stream.nextInt(16);
                int y = minY + stream.nextInt(maxY - minY);
                int z = chunkZ * 16 + stream.nextInt(16);
                sites.add(new int[]{ x, y, z });
            }
        }

        sortByDistance(sites, fromX, fromZ);
        return sites;
    }

    private static Object mCategoryUnchecked(Object stone)
    {
        try
        {
            return mCategory.invoke(stone);
        }
        catch (Exception e)
        {
            return null;
        }
    }

    /** Maps a GregTech ore layer name onto the catalogue id, or null for ores the panel does not list. */
    static String kindOfOre(String layerName)
    {
        if (layerName == null)
        {
            return null;
        }

        String name = layerName.toLowerCase();
        if (name.contains("naquadah"))
        {
            return "END_NAQUADAH_ASTEROID";
        }
        if (name.contains("scheelite") || name.contains("tungstate") || name.contains("tungsten"))
        {
            return "END_SCHEELITE_ASTEROID";
        }
        if (name.contains("platinum"))
        {
            return "END_PLATINUM_ASTEROID";
        }
        return null;
    }

    // ---------------------------------------------------------------- exclusions

    private static boolean generatesHere(long seed, int chunkX, int chunkZ, Random islandRandom)
    {
        if ((long) chunkX * chunkX + (long) chunkZ * chunkZ <= 256L)
        {
            return false;
        }
        if (nearHeeIsland(seed, chunkX, chunkZ, islandRandom))
        {
            return false;
        }
        return !nearChaosIsland(chunkX, chunkZ);
    }

    /**
     * The 7 chunk ring {@code HEEIslandScanner} uses, but computed from the seed instead of a server
     * side chunk provider: the client has no WorldServer, and GT's scanner returns "no islands" there.
     */
    private static boolean nearHeeIsland(long seed, int chunkX, int chunkZ, Random random)
    {
        // only cells whose window can reach the ring are considered; cells map to chunks with the
        // same "negative chunks shift back by 27 first" rule the generator uses.
        int minCellX = cellOf(chunkX - HEE_RANGE) - 1;
        int maxCellX = cellOf(chunkX + HEE_RANGE) + 1;
        int minCellZ = cellOf(chunkZ - HEE_RANGE) - 1;
        int maxCellZ = cellOf(chunkZ + HEE_RANGE) + 1;

        for (int cellZ = minCellZ; cellZ <= maxCellZ; cellZ++)
        {
            for (int cellX = minCellX; cellX <= maxCellX; cellX++)
            {
                long[] island = islandAt(seed, cellX, cellZ, random);
                if (island != null
                        && Math.abs(island[0] - chunkX) <= HEE_RANGE
                        && Math.abs(island[1] - chunkZ) <= HEE_RANGE)
                {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * {@code MapGenIsland#func_75047_a} (28 chunk cells, {@code nextInt(7) <= 4} and a distance based
     * chance). The dragon death count only shifts one discarded draw, so it is left at zero.
     */
    private static long[] islandAt(long seed, int cellX, int cellZ, Random random)
    {
        long key = ((long) cellX << 32) ^ (cellZ & 0xFFFFFFFFL);
        long[] cached = islandCache.get(key);
        if (cached != null)
        {
            return cached == ISLAND_EMPTY ? null : cached;
        }

        random.setSeed((long) cellX * 341873128712L + (long) cellZ * 132897987541L + seed + 358041L);
        random.nextInt(1);

        int gridX = cellX * 28 + random.nextInt(15);
        int gridZ = cellZ * 28 + random.nextInt(15);

        long[] result = null;
        float fx = (float) ((long) gridX * 16L + 104L);
        float fz = (float) ((long) gridZ * 16L + 104L);
        double dist = Math.sqrt((double) (fx * fx + fz * fz));

        if (dist >= 1600.0D && random.nextInt(7) <= 4)
        {
            double chance = 0.65D + 0.35D * linear2Incr(dist, 1600.0D, 4000.0D);
            if (chance >= 1.0D || random.nextDouble() < chance)
            {
                result = new long[]{ gridX, gridZ };
            }
        }

        islandCache.put(key, result == null ? ISLAND_EMPTY : result);
        return result;
    }

    private static int cellOf(int chunk)
    {
        return (chunk < 0 ? chunk - 27 : chunk) / 28;
    }

    private static double linear2Incr(double dist, double start, double end)
    {
        if (dist < start)
        {
            return 0.0D;
        }
        return dist > end ? 1.0D : (dist - start) / (end - start);
    }

    private static boolean nearChaosIsland(int chunkX, int chunkZ)
    {
        probeChaos();
        if (mNearestChaosIsland == null)
        {
            return false;
        }

        int radius = 200;
        if (fChaosRadius != null && galacticConfig != null)
        {
            try
            {
                radius = fChaosRadius.getInt(galacticConfig);
            }
            catch (Exception ignored)
            {
                // keep the default
            }
        }
        if (radius <= 0)
        {
            return false;
        }

        try
        {
            Object center = mNearestChaosIsland.invoke(null, Integer.valueOf(chunkX), Integer.valueOf(chunkZ));
            if (center == null)
            {
                return false;
            }
            long blockX = (long) chunkX * 16L + 8L;
            long blockZ = (long) chunkZ * 16L + 8L;
            long dx = blockX - fChaosX.getInt(center);
            long dz = blockZ - fChaosZ.getInt(center);
            return dx * dx + dz * dz <= (long) radius * (long) radius;
        }
        catch (Throwable t)
        {
            mNearestChaosIsland = null;
            return false;
        }
    }

    private static synchronized void probeChaos()
    {
        if (chaosProbed)
        {
            return;
        }
        chaosProbed = true;

        try
        {
            Class<?> override = Class.forName("com.brandon3055.draconicevolution.api.GeneratorOverride");
            mNearestChaosIsland = override.getMethod("getNearestChaosIslandCenter", int.class, int.class);
            Class<?> coordinates = Class.forName("net.minecraft.util.ChunkCoordinates");
            fChaosX = coordinates.getField("field_71574_a");
            fChaosZ = coordinates.getField("field_71573_c");

            Class<?> galacticGreg = Class.forName("galacticgreg.GalacticGreg");
            galacticConfig = galacticGreg.getField("GalacticConfig").get(null);
            fChaosRadius = galacticConfig.getClass().getField("ChaosIslandExclusionRadius");
        }
        catch (Throwable t)
        {
            mNearestChaosIsland = null;
            fChaosX = null;
            fChaosZ = null;
            fChaosRadius = null;
        }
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
        long dz = site[2] - fromZ;
        return dx * dx + dz * dz;
    }

    /** GregTech's XSTR: xorshift64 with {@code abs(last % bound)} instead of the JDK algorithm. */
    static final class XstrRng
    {
        private long seed;

        XstrRng(long seed)
        {
            this.seed = seed == 0L ? 42L : seed;
        }

        long seed()
        {
            return seed;
        }

        private long advance()
        {
            long x = seed;
            x ^= x << 21;
            x ^= x >>> 35;
            x ^= x << 4;
            seed = x;
            return x;
        }

        int nextInt(int bound)
        {
            // GT narrows to int *before* the modulo: (int) last % bound, not (int) (last % bound)
            int out = (int) advance() % bound;
            return out < 0 ? -out : out;
        }

        int nextInt()
        {
            return (int) (advance() & 0xFFFFFFFFL);
        }
    }
}
