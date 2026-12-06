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
 * [zhenzi] Seed only arithmetic for the space structures: the Galacticraft / GalaxySpace dungeons
 * and the Amun-Ra robot village and obsidian pyramid. The Galacticraft moon village is a per chunk
 * rule rather than a per cell one, so it lives in {@link MoonMarsFinder} instead.
 * <p>
 * All of these generate from the level seed alone - none of them touches the Random that Forge has
 * already consumed in {@code populate()} - so the positions below are exact, not candidates:
 * <ul>
 * <li>{@code MapGenDungeon.canGenDungeonAtCoords}: 44 chunk cells, salt {@code 4291754 + dimId},
 * one dungeon per cell at {@code cell * 44 + nextInt(44)}. The dimension id is whatever the pack
 * assigned in Galacticraft's config, which is 28 for the moon and 29 for Mars here, not the -28/-29
 * the upstream defaults use - the salt has to follow the config or every position shifts inside its
 * cell.</li>
 * <li>GalaxySpace only has its own dungeon class on <b>some</b> planets: Ceres and Io use
 * {@code GSMapGenDungeon} (flat salt {@code 4291726}, no dimension, so those two share one chunk
 * grid), while Enceladus, Proteus and Pluto still use Galacticraft's {@code MapGenDungeon} and
 * therefore take the {@code 4291754 + dimId} salt like the moon and Mars. Reading the import in
 * each chunk provider is the only way to tell which one a planet uses.</li>
 * <li>{@code GridVillageGenerator} / {@code PyramidGenerator}: 32 chunk cells,
 * {@code seed ^ salt ^ cellX ^ cellZ}.</li>
 * </ul>
 * <p>
 * The Galacticraft moon village is not here: {@code MapGenVillageMoon} seeds its Random with the
 * adjusted <b>chunk</b> coordinates instead of the cell index, so it cannot be expressed as one
 * candidate per cell. Feeding that formula cell indices is what made an earlier attempt report
 * nothing where the game builds a village; the per chunk test in {@link MoonMarsFinder} matches
 * {@code MoonVillage.dat}, so the formula was right and the input was wrong.
 * The block position is the chunk centre ({@code chunk * 16 + 8}) in every case. The Y is only
 * meaningful for the dungeons, where the game passes a fixed floor height.
 */
public final class SpaceFinder
{
    /** One predicted position. */
    public static final class Site
    {
        public final int x;
        public final int z;
        public final int y;
        /** False when {@link #y} is only a sea level placeholder. */
        public final boolean yKnown;

        Site(int x, int y, int z, boolean yKnown)
        {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yKnown = yKnown;
        }
    }

    private static final int DUNGEON_SPACING = 44;
    private static final long DUNGEON_SALT = 4291754L;
    private static final long GALAXYSPACE_DUNGEON_SALT = 4291726L;
    private static final long AMUNRA_VILLAGE_SALT = 1098540180186541L;
    private static final long AMUNRA_PYRAMID_SALT = 549865610521L;

    /** Floor height the planet's chunk provider passes to {@code generateUsingArrays}. */
    private static final int MOON_DUNGEON_Y = 25;
    private static final int PLANET_DUNGEON_Y = 30;
    /** Villages and pyramids sit on the surface, which needs world generation to know. */
    private static final int SURFACE_GUESS_Y = 64;

    private SpaceFinder()
    {
    }

    /**
     * @return the sites for this catalog id sorted by distance from the reference point, an empty
     * list when there is none in range, or null when the id is not a space structure
     */
    /**
     * @param dimensionId the dimension the kind belongs to; the Galacticraft dungeon salt is built
     *                    from it, so it must be the id the pack actually configured
     */
    public static List<Site> search(long seed, String kindId, int dimensionId, int fromX, int fromZ,
                                    int radiusChunks)
    {
        List<Site> sites;

        if ("MOON_DUNGEON".equals(kindId))
        {
            sites = cellSites(seed + DUNGEON_SALT + dimensionId, DUNGEON_SPACING, fromX, fromZ,
                    radiusChunks, MOON_DUNGEON_Y);
        }
        else if (usesGalacticraftDungeon(kindId))
        {
            sites = cellSites(seed + DUNGEON_SALT + dimensionId, DUNGEON_SPACING, fromX, fromZ,
                    radiusChunks, PLANET_DUNGEON_Y);
        }
        else if (usesGalaxySpaceDungeon(kindId))
        {
            sites = cellSites(seed + GALAXYSPACE_DUNGEON_SALT, DUNGEON_SPACING, fromX, fromZ,
                    radiusChunks, PLANET_DUNGEON_Y);
        }
        else if ("ANUBIS_ROBOT_VILLAGE".equals(kindId))
        {
            sites = amunraSites(seed, AMUNRA_VILLAGE_SALT, fromX, fromZ, radiusChunks);
        }
        else if ("HORUS_OBSIDIAN_PYRAMID".equals(kindId))
        {
            sites = amunraSites(seed, AMUNRA_PYRAMID_SALT, fromX, fromZ, radiusChunks);
        }
        else
        {
            return null;
        }

        sortByDistance(sites, fromX, fromZ);
        return sites;
    }

    /** Planets whose chunk provider still uses Galacticraft's own dungeon class. */
    private static boolean usesGalacticraftDungeon(String kindId)
    {
        return "MARS_DUNGEON".equals(kindId) || "ENCELADUS_DUNGEON".equals(kindId)
                || "PROTEUS_DUNGEON".equals(kindId) || "PLUTO_DUNGEON".equals(kindId);
    }

    /** The two GalaxySpace planets that switched to the GS dungeon class (flat salt, no dimension). */
    private static boolean usesGalaxySpaceDungeon(String kindId)
    {
        return "CERES_DUNGEON".equals(kindId) || "IO_DUNGEON".equals(kindId);
    }

    /**
     * One structure per {@code spacing} chunk cell at {@code cell * spacing + nextInt(spacing)},
     * with the cell seeded by the vanilla region formula plus a salt.
     */
    private static List<Site> cellSites(long saltedSeed, int spacing, int fromX, int fromZ,
                                        int radiusChunks, int y)
    {
        List<Site> sites = new ArrayList<Site>();

        int minCellX = cellIndex(chunkOf(fromX) - radiusChunks, spacing);
        int maxCellX = cellIndex(chunkOf(fromX) + radiusChunks, spacing) + 1;
        int minCellZ = cellIndex(chunkOf(fromZ) - radiusChunks, spacing);
        int maxCellZ = cellIndex(chunkOf(fromZ) + radiusChunks, spacing) + 1;

        for (int cellZ = minCellZ; cellZ <= maxCellZ; cellZ++)
        {
            for (int cellX = minCellX; cellX <= maxCellX; cellX++)
            {
                long seed = (long) cellX * 341873128712L + (long) cellZ * 132897987541L + saltedSeed;
                Random random = new Random(seed);
                int chunkX = cellX * spacing + random.nextInt(spacing);
                int chunkZ = cellZ * spacing + random.nextInt(spacing);
                addIfInRange(sites, chunkX * 16 + 8, chunkZ * 16 + 8, y, true, fromX, fromZ, radiusChunks);
            }
        }

        return sites;
    }

    /**
     * Amun-Ra places one structure per 32 chunk super chunk: the cell is seeded with
     * {@code seed ^ salt ^ cellX ^ cellZ} and the structure sits somewhere inside the cell.
     */
    private static List<Site> amunraSites(long seed, long salt, int fromX, int fromZ, int radiusChunks)
    {
        List<Site> sites = new ArrayList<Site>();

        int minCellX = (chunkOf(fromX) - radiusChunks) >> 5;
        int maxCellX = ((chunkOf(fromX) + radiusChunks) >> 5) + 1;
        int minCellZ = (chunkOf(fromZ) - radiusChunks) >> 5;
        int maxCellZ = ((chunkOf(fromZ) + radiusChunks) >> 5) + 1;

        for (int cellZ = minCellZ; cellZ <= maxCellZ; cellZ++)
        {
            for (int cellX = minCellX; cellX <= maxCellX; cellX++)
            {
                Random random = new Random(seed ^ salt ^ (long) cellX ^ (long) cellZ);
                int chunkX = (cellX << 5) + random.nextInt(32);
                int chunkZ = (cellZ << 5) + random.nextInt(32);
                addIfInRange(sites, chunkX * 16 + 8, chunkZ * 16 + 8, SURFACE_GUESS_Y, false,
                        fromX, fromZ, radiusChunks);
            }
        }

        return sites;
    }

    /**
     * The cell a chunk belongs to, matching the game: negative chunks are shifted back by one cell
     * before the division so the cells stay contiguous across the origin.
     */
    private static int cellIndex(int chunk, int spacing)
    {
        int shifted = chunk < 0 ? chunk - (spacing - 1) : chunk;
        return shifted / spacing;
    }

    private static int chunkOf(int block)
    {
        return block >> 4;
    }

    private static void addIfInRange(List<Site> sites, int x, int z, int y, boolean yKnown,
                                     int fromX, int fromZ, int radiusChunks)
    {
        if (Math.abs(x - fromX) > radiusChunks * 16 || Math.abs(z - fromZ) > radiusChunks * 16)
        {
            return;
        }

        sites.add(new Site(x, y, z, yKnown));
    }

    private static void sortByDistance(List<Site> sites, final int fromX, final int fromZ)
    {
        Collections.sort(sites, new Comparator<Site>()
        {
            @Override
            public int compare(Site left, Site right)
            {
                return Long.compare(squaredDistance(left, fromX, fromZ), squaredDistance(right, fromX, fromZ));
            }
        });
    }

    private static long squaredDistance(Site site, int fromX, int fromZ)
    {
        long dx = site.x - fromX;
        long dz = site.z - fromZ;
        return dx * dx + dz * dz;
    }
}
