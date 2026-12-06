/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.util.Random;

/**
 * [zhenzi] The random stream FML hands to every {@code IWorldGenerator}.
 * <p>
 * {@code GameRegistry.generateWorld} reseeds one shared stream before <b>each</b> generator, so a
 * mod's first {@code nextInt} only depends on the world seed and the chunk:
 *
 * <pre>
 * xSeed = new Random(seed).nextLong() &gt;&gt; 3
 * zSeed = new Random(seed).nextLong() &gt;&gt; 3
 * chunkSeed = (xSeed * chunkX + zSeed * chunkZ) ^ seed
 * </pre>
 * <p>
 * That is the whole point of being able to predict per chunk generators offline: the stream does not
 * care what ran before them in the generator list.
 */
public final class ChunkSeedRandom
{
    private ChunkSeedRandom()
    {
    }

    /** Seed of the per generator stream for one chunk. */
    public static long chunkSeed(long worldSeed, int chunkX, int chunkZ)
    {
        Random seeder = new Random(worldSeed);
        long xSeed = seeder.nextLong() >> 3;
        long zSeed = seeder.nextLong() >> 3;
        return (xSeed * (long) chunkX + zSeed * (long) chunkZ) ^ worldSeed;
    }

    /**
     * A random positioned exactly where {@code generate()} would start. Reused {@link Random}
     * instances should call {@code setSeed(chunkSeed(...))} instead of allocating one per chunk - a
     * radius 1024 sweep visits four million chunks.
     */
    public static Random forChunk(long worldSeed, int chunkX, int chunkZ)
    {
        return new Random(chunkSeed(worldSeed, chunkX, chunkZ));
    }
}
