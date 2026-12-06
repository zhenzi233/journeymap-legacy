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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import journeymap.common.Journeymap;

/**
 * [zhenzi] RWG2's own landmarks (lava caves and river junctions) plus AE2 meteorites.
 * <p>
 * Unlike the biome dependent finders in {@link StructureFinder} this one does not re-implement
 * anything: RWG2 already exposes the pure, world free arithmetic on
 * {@code rwg2.world.ChunkManagerRealistic} (the very class Chunkbase ports to JavaScript), so the
 * exact answers are one reflective call away. Everything degrades to "unavailable" when RWG2 or
 * AE2 is missing.
 * <p>
 * How the two RWG2 landmarks work, from the decompiled pack sources
 * ({@code LandmarkDecorations}, {@code RiverJunctionLandmark}):
 * <ul>
 * <li><b>Lava cave</b> - {@code getLavaCaveCenterCoordinates(x, z)} returns the packed centre of the
 * cave belonging to that point (or {@code Long.MIN_VALUE}). The decoration runs only in the chunk
 * that contains the centre and never inside a volcano vicinity, so a per chunk probe that also runs
 * that guard reports each cave exactly once. The centre then carries either a natural Nether portal
 * or a LootGames puzzle pillar, decided by
 * {@code mix(seed ^ centre ^ -3335678366873096957L) & 3 == 0}.</li>
 * <li><b>River junction</b> - a junction only exists where {@code getRiverJunctionStrength} peaks
 * above 0.82 and a mountain chain is nearby; {@code RiverJunctionLandmark.findCenter} does that work
 * for us, {@code pickCenterpiece} says whether it carries a lit Twilight portal, an unlit pool or a
 * LootGames puzzle, and {@code hasStrongerCenter} resolves rival centres so each junction is built
 * exactly once.</li>
 * </ul>
 * Sampled in rings around the player and stopped as soon as enough sites of the requested subtype
 * were collected, so the common case costs a few thousand probes instead of millions.
 */
public final class RwgLandmarks
{
    /** Subtypes reported for lava caves. */
    public static final String NETHER_PORTAL = "NETHER_PORTAL";
    public static final String LAVA_PUZZLE = "PUZZLE";
    /** Subtypes reported for river junctions (the RWG2 enum names). */
    public static final String LIT_PORTAL = "LIT_PORTAL";
    public static final String UNLIT_PORTAL = "UNLIT_PORTAL";
    public static final String RIVER_PUZZLE = "PUZZLE";
    /** Reported when the content mod that builds the centrepiece is missing. */
    public static final String PLAIN = "PLAIN";
    /** Subtypes reported for meteorites. */
    public static final String METEOR_SURFACE = "SURFACE";
    public static final String METEOR_UNDERGROUND = "UNDERGROUND";

    /** The pillar top of a lava cave chamber, where the portal / puzzle block sits. */
    private static final int LAVA_CAVE_Y = 39;
    /** The platform a river junction grows on top of the river. */
    private static final int RIVER_JUNCTION_Y = 64;
    /** Where AE2 puts the centre of a meteorite that rolls the underground variant. */
    private static final int METEOR_UNDERGROUND_Y = 128;

    /** Salt RWG2 uses to pick the lava cave centrepiece (same as Chunkbase's 0xD1B54A32D192ED03). */
    private static final long LAVA_CENTERPIECE_SALT = -3335678366873096957L;

    /** How many sites of the wanted subtype to gather before the ring walk stops. */
    private static final int CANDIDATE_LIMIT = 6;

    /**
     * Hard cap on chunk probes per search. A 512 chunk radius is over three million chunks, which is
     * far more RWG2 noise sampling than a GUI click should ever block on.
     */
    private static final int CHUNK_BUDGET = 400000;

    /** AE2 defaults, overridden by the mod's own config when it can be read. */
    private static final int AE2_GRID = 707;
    private static final double AE2_CHANCE = 0.3D;

    public static final class Site
    {
        public final int x;
        public final int z;
        /** Known block height, or -1 to let the caller use the surface. */
        public final int y;
        public final String subtype;

        Site(int x, int z, int y, String subtype)
        {
            this.x = x;
            this.z = z;
            this.y = y;
            this.subtype = subtype;
        }
    }

    private RwgLandmarks()
    {
    }

    // ------------------------------------------------------------------ RWG2

    private static volatile boolean probed;
    private static volatile boolean ready;
    private static Method lavaCenterMethod;
    private static Method volcanoVicinityMethod;
    private static Method junctionStrengthMethod;
    private static Method findCenterMethod;
    private static Method pickCenterpieceMethod;
    private static Method hasStrongerCenterMethod;

    /** True when RWG2 is present and its landmark entry points could be resolved. */
    public static boolean available()
    {
        return probe() && RwgBiomeSampler.managerForLandmarks() != null;
    }

    private static synchronized boolean probe()
    {
        if (probed)
        {
            return ready;
        }

        try
        {
            Class<?> managerClass = Class.forName("rwg2.world.ChunkManagerRealistic");
            Class<?> junctionClass = Class.forName("rwg2.support.RiverJunctionLandmark");
            lavaCenterMethod = managerClass.getMethod("getLavaCaveCenterCoordinates", int.class, int.class);
            volcanoVicinityMethod = managerClass.getMethod("getVolcanoVicinityCoordinates", int.class, int.class);
            junctionStrengthMethod = managerClass.getMethod("getRiverJunctionStrength", int.class, int.class);
            findCenterMethod = junctionClass.getMethod("findCenter", managerClass, int.class, int.class);
            pickCenterpieceMethod = junctionClass.getMethod("pickCenterpiece", long.class, int.class, int.class);
            hasStrongerCenterMethod = junctionClass.getMethod("hasStrongerCenter", managerClass, long.class,
                    int.class, int.class);
            ready = true;
        }
        catch (Throwable t)
        {
            ready = false;
            Journeymap.getLogger().warn("[zhenzi] RWG2 landmark sampler unavailable: {}", String.valueOf(t));
        }
        probed = true;

        return ready;
    }

    /**
     * Lava cave centres carrying the requested subtype, nearest first.
     *
     * @param wantedSubtype one of {@link #NETHER_PORTAL} / {@link #LAVA_PUZZLE}, or null for all
     */
    public static List<Site> lavaCaves(long seed, int fromX, int fromZ, int radiusChunks, String wantedSubtype)
    {
        Map<Long, Site> found = new LinkedHashMap<Long, Site>();
        Object manager = RwgBiomeSampler.managerForLandmarks();
        if (manager == null)
        {
            return new ArrayList<Site>();
        }

        final String wanted = wantedSubtype;
        scan(manager, seed, fromX, fromZ, radiusChunks, wanted, found, new Visitor()
        {
            @Override
            public void visit(Object mgr, long levelSeed, int chunkX, int chunkZ, Map<Long, Site> out, String filter)
            {
                visitLavaCave(mgr, levelSeed, chunkX, chunkZ, out, filter);
            }
        });
        return sortMap(found, fromX, fromZ);
    }

    /**
     * River junction centres carrying the requested centrepiece, nearest first.
     *
     * @param wantedSubtype one of {@link #LIT_PORTAL} / {@link #UNLIT_PORTAL} / {@link #RIVER_PUZZLE}
     */
    public static List<Site> riverJunctions(long seed, int fromX, int fromZ, int radiusChunks, String wantedSubtype)
    {
        Map<Long, Site> found = new LinkedHashMap<Long, Site>();
        Object manager = RwgBiomeSampler.managerForLandmarks();
        if (manager == null)
        {
            return new ArrayList<Site>();
        }

        scan(manager, seed, fromX, fromZ, radiusChunks, wantedSubtype, found, new Visitor()
        {
            @Override
            public void visit(Object mgr, long levelSeed, int chunkX, int chunkZ, Map<Long, Site> out, String filter)
            {
                visitJunction(mgr, levelSeed, chunkX, chunkZ, out, filter);
            }
        });
        return sortMap(found, fromX, fromZ);
    }

    private interface Visitor
    {
        void visit(Object manager, long seed, int chunkX, int chunkZ, Map<Long, Site> out, String wanted);
    }

    /**
     * Walks chunk rings outward from the player and stops once enough matching sites were collected,
     * so a landmark a few hundred blocks away costs a few thousand probes instead of millions.
     */
    private static void scan(Object manager, long seed, int fromX, int fromZ, int radiusChunks,
                             String wanted, Map<Long, Site> found, Visitor visitor)
    {
        int centerChunkX = fromX >> 4;
        int centerChunkZ = fromZ >> 4;
        int visited = 0;

        for (int ring = 0; ring <= radiusChunks && found.size() < CANDIDATE_LIMIT; ring++)
        {
            for (int dx = -ring; dx <= ring && found.size() < CANDIDATE_LIMIT; dx++)
            {
                visitor.visit(manager, seed, centerChunkX + dx, centerChunkZ - ring, found, wanted);
                if (ring > 0)
                {
                    visitor.visit(manager, seed, centerChunkX + dx, centerChunkZ + ring, found, wanted);
                }
            }
            for (int dz = -ring + 1; dz < ring && found.size() < CANDIDATE_LIMIT; dz++)
            {
                visitor.visit(manager, seed, centerChunkX - ring, centerChunkZ + dz, found, wanted);
                if (ring > 0)
                {
                    visitor.visit(manager, seed, centerChunkX + ring, centerChunkZ + dz, found, wanted);
                }
            }

            visited += ring * 8;
            if (visited > CHUNK_BUDGET)
            {
                Journeymap.getLogger().info("[zhenzi] landmark search stopped at the chunk budget");
                return;
            }
        }
    }

    private static void visitLavaCave(Object manager, long seed, int chunkX, int chunkZ, Map<Long, Site> out,
                                      String wanted)
    {
        try
        {
            Object packedValue = lavaCenterMethod.invoke(manager, Integer.valueOf(chunkX * 16 + 8),
                    Integer.valueOf(chunkZ * 16 + 8));
            long packed = ((Long) packedValue).longValue();
            if (packed == Long.MIN_VALUE)
            {
                return;
            }

            int x = (int) (packed >> 32);
            int z = (int) packed;
            // RWG2 decorates the cave only from the chunk that holds its centre, and never in a
            // volcano vicinity (LandmarkDecorations.decorateLavaCenter).
            if ((x >> 4) != chunkX || (z >> 4) != chunkZ)
            {
                return;
            }
            Object vicinity = volcanoVicinityMethod.invoke(manager, Integer.valueOf(x), Integer.valueOf(z));
            if (((Long) vicinity).longValue() != Long.MIN_VALUE)
            {
                return;
            }

            long choice = mix(seed ^ packed ^ LAVA_CENTERPIECE_SALT);
            String subtype;
            if ((choice & 3L) == 0L)
            {
                subtype = NETHER_PORTAL;
            }
            else
            {
                subtype = isModLoaded("lootgames") ? LAVA_PUZZLE : PLAIN;
            }
            if (wanted != null && !wanted.equals(subtype))
            {
                return;
            }

            long key = ((long) x << 32) ^ (z & 0xffffffffL);
            if (!out.containsKey(Long.valueOf(key)))
            {
                out.put(Long.valueOf(key), new Site(x, z, LAVA_CAVE_Y, subtype));
            }
        }
        catch (Throwable ignored)
        {
            // a single failed probe must not abort the scan
        }
    }

    private static void visitJunction(Object manager, long seed, int chunkX, int chunkZ, Map<Long, Site> out,
                                      String wanted)
    {
        try
        {
            Object strengthValue = junctionStrengthMethod.invoke(manager, Integer.valueOf(chunkX * 16 + 8),
                    Integer.valueOf(chunkZ * 16 + 8));
            if (((Float) strengthValue).floatValue() <= 0.0F)
            {
                return;
            }

            Object centerValue = findCenterMethod.invoke(null, manager, Integer.valueOf(chunkX * 16),
                    Integer.valueOf(chunkZ * 16));
            if (centerValue == null)
            {
                return;
            }

            int[] center = (int[]) centerValue;
            Object pieceValue = pickCenterpieceMethod.invoke(null, Long.valueOf(seed),
                    Integer.valueOf(center[0]), Integer.valueOf(center[1]));
            String subtype = String.valueOf(pieceValue);
            if ("NONE".equals(subtype))
            {
                return;
            }
            if (!PLAIN.equals(subtype) && !centrepieceModPresent(subtype))
            {
                subtype = PLAIN;
            }
            if (wanted != null && !wanted.equals(subtype))
            {
                return;
            }

            Object strongerValue = hasStrongerCenterMethod.invoke(null, manager, Long.valueOf(seed),
                    Integer.valueOf(center[0]), Integer.valueOf(center[1]));
            if (Boolean.TRUE.equals(strongerValue))
            {
                return;
            }

            long key = ((long) center[0] << 32) ^ (center[1] & 0xffffffffL);
            out.put(Long.valueOf(key), new Site(center[0], center[1], RIVER_JUNCTION_Y, subtype));
        }
        catch (Throwable ignored)
        {
            // keep scanning
        }
    }

    /** A lit/unlit portal needs Twilight Forest, a puzzle needs LootGames; without them RWG2 left a bare spot. */
    private static boolean centrepieceModPresent(String subtype)
    {
        if (RIVER_PUZZLE.equals(subtype))
        {
            return isModLoaded("lootgames");
        }
        return isModLoaded("TwilightForest");
    }

    private static boolean isModLoaded(String modId)
    {
        try
        {
            return cpw.mods.fml.common.Loader.isModLoaded(modId);
        }
        catch (Throwable t)
        {
            return true;
        }
    }

    /** The 64 bit mixer RWG2 uses to turn a seed and a position into a centrepiece choice. */
    static long mix(long value)
    {
        value ^= value >>> 30;
        value *= -4658895280553007687L;
        value ^= value >>> 27;
        value *= -7723592293110705685L;
        return value ^ value >>> 31;
    }

    // ------------------------------------------------------------------ AE2

    private static volatile boolean ae2Probed;
    private static int ae2Grid = AE2_GRID;
    private static double ae2Chance = AE2_CHANCE;

    /**
     * AE2 meteorite centres nearest first.
     * <p>
     * {@code MeteoriteWorldGen} walks a square grid of {@code minMeteoriteDistance} blocks (707 here),
     * seeds a Random from the world seed and the grid index, rolls the spawn chance, then picks the
     * centre inside the cell with a 10% margin. All of that is pure arithmetic on the level seed, so
     * the prediction is exact; only whether the placer finds room for the crater is left to terrain.
     */
    public static List<Site> ae2Meteorites(long seed, int fromX, int fromZ, int radiusChunks)
    {
        List<Site> found = new ArrayList<Site>();
        readAe2Config();

        int grid = ae2Grid;
        int margin = Math.max(1, grid / 10);
        int span = grid - 2 * margin;
        int reach = radiusChunks * 16;
        int minX = fromX - reach;
        int maxX = fromX + reach;
        int minZ = fromZ - reach;
        int maxZ = fromZ + reach;

        int gridX0 = Math.floorDiv(minX, grid) - 1;
        int gridX1 = Math.floorDiv(maxX, grid) + 1;
        int gridZ0 = Math.floorDiv(minZ, grid) - 1;
        int gridZ1 = Math.floorDiv(maxZ, grid) + 1;

        for (int gridX = gridX0; gridX <= gridX1; gridX++)
        {
            for (int gridZ = gridZ0; gridZ <= gridZ1; gridZ++)
            {
                Random random = gridRandom(seed, gridX, gridZ);
                boolean surface = random.nextDouble() < ae2Chance;
                int x = gridX * grid + random.nextInt(span) + margin;
                int z = gridZ * grid + random.nextInt(span) + margin;
                // MeteoriteWorldGen rolls the depth unconditionally, so keep the sequence in sync.
                random.nextInt(20);

                if (x >= minX && x <= maxX && z >= minZ && z <= maxZ)
                {
                    found.add(new Site(x, z, surface ? -1 : METEOR_UNDERGROUND_Y,
                            surface ? METEOR_SURFACE : METEOR_UNDERGROUND));
                }
            }
        }

        return sort(found, fromX, fromZ);
    }

    /** {@code Platform.seedFromGrid}: two shifted longs blended with the grid index. */
    private static Random gridRandom(long seed, int gridX, int gridZ)
    {
        Random random = new Random(seed);
        long xSeed = random.nextLong() >> 3;
        long zSeed = random.nextLong() >> 3;
        random.setSeed((xSeed * gridX + zSeed * gridZ) ^ seed);
        return random;
    }

    /**
     * Reads the pack's AE2 worldgen settings when the mod is present, so a changed distance or
     * chance in the config does not silently make the prediction wrong.
     */
    private static synchronized void readAe2Config()
    {
        if (ae2Probed)
        {
            return;
        }

        try
        {
            Class<?> configClass = Class.forName("appeng.core.AEConfig");
            Object instance = configClass.getField("instance").get(null);
            if (instance == null)
            {
                return;
            }
            Field distanceField = configClass.getField("minMeteoriteDistance");
            Field chanceField = configClass.getField("meteoriteSpawnChance");
            Integer distance = dimensionValue((String[]) distanceField.get(instance), 0);
            Double chance = dimensionChance((String[]) chanceField.get(instance), 0);
            if (distance != null && distance.intValue() >= 8)
            {
                ae2Grid = distance.intValue();
            }
            if (chance != null)
            {
                ae2Chance = chance.doubleValue();
            }
        }
        catch (Throwable ignored)
        {
            // keep the defaults; the prediction is still right for a stock config
        }
        ae2Probed = true;
    }

    private static Integer dimensionValue(String[] entries, int dimension)
    {
        Integer fallback = null;
        if (entries == null)
        {
            return null;
        }
        for (String entry : entries)
        {
            if (entry == null)
            {
                continue;
            }
            String[] split = entry.split("=");
            if (split.length != 2)
            {
                continue;
            }
            try
            {
                String key = split[0].trim();
                int value = Integer.parseInt(split[1].trim());
                if (key.equals(String.valueOf(dimension)))
                {
                    return Integer.valueOf(value);
                }
                if (key.equals("0") && fallback == null)
                {
                    fallback = Integer.valueOf(value);
                }
            }
            catch (NumberFormatException ignored)
            {
                // skip malformed entries
            }
        }
        return fallback;
    }

    private static Double dimensionChance(String[] entries, int dimension)
    {
        Double fallback = null;
        if (entries == null)
        {
            return null;
        }
        for (String entry : entries)
        {
            if (entry == null)
            {
                continue;
            }
            String[] split = entry.split("=");
            if (split.length != 2)
            {
                continue;
            }
            try
            {
                String key = split[0].trim();
                double value = Double.parseDouble(split[1].trim());
                if (key.equals(String.valueOf(dimension)))
                {
                    return Double.valueOf(value);
                }
                if (key.equals("0") && fallback == null)
                {
                    fallback = Double.valueOf(value);
                }
            }
            catch (NumberFormatException ignored)
            {
                // skip malformed entries
            }
        }
        return fallback;
    }

    // ------------------------------------------------------------------ helpers

    /** Keeps only the sites with the requested subtype. */
    public static List<Site> filter(List<Site> sites, String subtype)
    {
        List<Site> result = new ArrayList<Site>(sites.size());
        for (Site site : sites)
        {
            if (subtype.equals(site.subtype))
            {
                result.add(site);
            }
        }
        return result;
    }

    private static List<Site> sortMap(Map<Long, Site> sites, final int fromX, final int fromZ)
    {
        return sort(new ArrayList<Site>(sites.values()), fromX, fromZ);
    }

    private static List<Site> sort(List<Site> sites, final int fromX, final int fromZ)
    {
        List<Site> result = new ArrayList<Site>(sites);
        Collections.sort(result, new Comparator<Site>()
        {
            @Override
            public int compare(Site left, Site right)
            {
                return Double.compare(squaredDistance(left, fromX, fromZ), squaredDistance(right, fromX, fromZ));
            }
        });
        return result;
    }

    private static double squaredDistance(Site site, int fromX, int fromZ)
    {
        double dx = site.x - fromX;
        double dz = site.z - fromZ;
        return dx * dx + dz * dz;
    }
}
