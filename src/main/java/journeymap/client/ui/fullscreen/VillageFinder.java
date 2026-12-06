/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import net.minecraft.world.biome.BiomeGenBase;

/**
 * [zhenzi] Village placement for GTNH.
 * <p>
 * Vanilla {@code MapGenVillage} uses a 32/8 grid over the three vanilla biomes; VillageNames 4
 * replaces both numbers (config "Spacing Median 40 / Range 10" -> distance 50 / separation 30) and
 * widens the biome whitelist to the 105 names in its profile. That profile is read from the
 * Chunkbase function pack (rwg2/profile.json, villages.biomeNames), which is the same list the
 * in-game generator uses.
 * <p>
 * One candidate per grid cell: {@code Random(gx*341873128712 + gz*132897987541 + seed + 10387312)}
 * then an offset of {@code nextInt(20)} inside the cell, and the candidate only counts when the
 * biome at that block is whitelisted.
 */
public final class VillageFinder
{
    public static final int DISTANCE = 50;
    public static final int SEPARATION = 30;
    private static final int SALT = 10387312;

    private static final Set<String> BIOMES = new HashSet<String>(Arrays.asList(
            "Plains", "Desert", "Forest", "Taiga", "Swampland", "Ice Plains", "MushroomIsland", "Jungle",
            "JungleEdge", "Birch Forest", "Roofed Forest", "Cold Taiga", "Mega Taiga", "Savanna", "Mesa",
            "Sunflower Plains", "Desert M", "Flower Forest", "Jungle Edge", "Birch Forest M", "Mega Spruce Taiga",
            "Bamboo Forest", "Bayou", "Bog", "Boreal Forest", "Chaparral", "Cherry Blossom Grove",
            "Coniferous Forest", "Snowy Coniferous Forest", "Deciduous Forest", "Dense Forest",
            "Eucalyptus Forest", "Flower Field", "Flower Island", "Frost Forest", "Fungi Forest", "Garden",
            "Grassland", "Grove", "Heathland", "Highland", "Lavender Fields", "Lush Swamp", "Maple Woods",
            "Meadow", "Mountain", "Mystic Grove", "Orchard", "Outback", "Prairie", "Rainforest",
            "Redwood Forest", "RedwoodForest", "Sacred Springs", "Seasonal Forest", "Shield", "Shrubland",
            "Steppe", "Temperate Rainforest", "Tropical Island", "Tropical Rainforest", "Tundra", "Wetland",
            "Woodland", "Xeric Shrubland", "Meadow Forest", "Oasis", "Scrubland", "Seasonal Forest Clearing",
            "Spruce Woods", "Mountain Foothills", "MountainFoothills", "Rocky Steppe", "Autumn Woods",
            "Mini Jungle", "Mountain Taiga", "Pine Forest", "Redwood Lush", "Lush Redwoods", "Snowy Forest",
            "Snow Forest", "Snowy Rainforest", "Woodlands", "Autumn Forest", "Badlands", "Highlands",
            "Lowlands", "Pinelands", "Sahel", "Tall Pine Forest", "Tropics", "BiomeAppleTree", "BiomeBarley",
            "BiomeCedarForest", "BiomeFertileForest", "BiomeFlower", "BiomeFlowerPall", "BiomeForestFX",
            "BiomeLavender", "BiomeMagic", "BiomeOasis", "BiomePineForest", "BiomeRichForest",
            "BiomeSnowmountain", "BiomeTallGrass"));

    private VillageFinder()
    {
    }

    /**
     * Every village inside the chunk radius, nearest first. Empty when RWG2 sampling is unavailable.
     */
    public static List<int[]> villages(long seed, int fromX, int fromZ, int radiusChunks)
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

        int gridX0 = Math.floorDiv(minChunkX - DISTANCE, DISTANCE);
        int gridX1 = Math.floorDiv(maxChunkX + DISTANCE, DISTANCE);
        int gridZ0 = Math.floorDiv(minChunkZ - DISTANCE, DISTANCE);
        int gridZ1 = Math.floorDiv(maxChunkZ + DISTANCE, DISTANCE);

        for (int gridX = gridX0; gridX <= gridX1; gridX++)
        {
            for (int gridZ = gridZ0; gridZ <= gridZ1; gridZ++)
            {
                Random random = new Random((long) gridX * 341873128712L + (long) gridZ * 132897987541L
                        + seed + SALT);
                int chunkX = gridX * DISTANCE + random.nextInt(DISTANCE - SEPARATION);
                int chunkZ = gridZ * DISTANCE + random.nextInt(DISTANCE - SEPARATION);

                if (chunkX < minChunkX || chunkX > maxChunkX || chunkZ < minChunkZ || chunkZ > maxChunkZ)
                {
                    continue;
                }

                BiomeGenBase biome = RwgBiomeSampler.biomeAt(chunkX * 16 + 8, chunkZ * 16 + 8);
                if (biome == null || !isVillageBiome(biome))
                {
                    continue;
                }

                found.add(new int[]{ chunkX * 16 + 8, chunkZ * 16 + 8 });
            }
        }

        Collections.sort(found, new Comparator<int[]>()
        {
            @Override
            public int compare(int[] left, int[] right)
            {
                return Integer.compare(distanceSquared(left, fromX, fromZ), distanceSquared(right, fromX, fromZ));
            }
        });

        return found;
    }

    private static int distanceSquared(int[] point, int fromX, int fromZ)
    {
        int dx = point[0] - fromX;
        int dz = point[1] - fromZ;
        return (dx * dx) + (dz * dz);
    }

    private static boolean isVillageBiome(BiomeGenBase biome)
    {
        return biome.biomeName != null && BIOMES.contains(biome.biomeName);
    }
}
