/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;

import journeymap.common.Journeymap;
import net.minecraft.client.Minecraft;
import net.minecraft.util.IChatComponent;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.common.MinecraftForge;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/**
 * [zhenzi] Resolves the level seed for structure prediction.
 * <p>
 * Single player: straight from the world. Multiplayer: 1.7.10 never sends the seed to the client,
 * so an operator asks the server with {@code /seed} and we scrape the reply. When that is not
 * possible (not OP, server without the command) the seed can be pinned in
 * {@code config/journeymap-seed.txt} (first line, plain number).
 */
public final class SeedStore
{
    private static final long REPLY_TIMEOUT_MS = 8000L;
    private static final SeedStore INSTANCE = new SeedStore();

    private static boolean registered;
    private static Long cached;
    private static long requestedAt;
    private static Runnable pending;
    private static Runnable pendingFailure;

    private SeedStore()
    {
    }

    /**
     * @return the seed, or null when it is still unknown (call {@link #requestSeed} next).
     */
    public static Long knownSeed(Minecraft mc)
    {
        if (mc.isSingleplayer() && mc.theWorld != null)
        {
            return mc.theWorld.getSeed();
        }
        if (cached != null)
        {
            return cached;
        }
        return readSeedFile();
    }

    /**
     * Asks the server for the seed and runs the callback once it arrives. Requires operator
     * permissions; silently does nothing when the reply never comes.
     */
    public static void requestSeed(Minecraft mc, Runnable then, Runnable onFailure)
    {
        if (mc.thePlayer == null)
        {
            return;
        }
        if (!registered)
        {
            MinecraftForge.EVENT_BUS.register(INSTANCE);
            registered = true;
        }

        pending = then;
        pendingFailure = onFailure;
        requestedAt = Minecraft.getSystemTime();
        mc.thePlayer.sendChatMessage("/seed");
    }

    @SubscribeEvent
    public void onChat(ClientChatReceivedEvent event)
    {
        if (pending == null)
        {
            return;
        }
        if (Minecraft.getSystemTime() - requestedAt > REPLY_TIMEOUT_MS)
        {
            pending = null;
            pendingFailure = null;
            return;
        }

        Long value = lastNumber(event.message);
        Runnable callback = pending;
        Runnable failure = pendingFailure;
        pending = null;
        pendingFailure = null;

        if (value == null)
        {
            // the server answered but without a seed (no permission, disabled command, ...)
            if (failure != null)
            {
                failure.run();
            }
            return;
        }

        cached = value;
        callback.run();
    }

    private static Long lastNumber(IChatComponent message)
    {
        if (message == null)
        {
            return null;
        }

        String text = message.getUnformattedText();
        Long value = null;
        int index = 0;

        while (index < text.length())
        {
            char c = text.charAt(index);
            if (c == '-' || Character.isDigit(c))
            {
                int start = index;
                index++;
                while (index < text.length() && Character.isDigit(text.charAt(index)))
                {
                    index++;
                }
                try
                {
                    value = Long.parseLong(text.substring(start, index));
                }
                catch (NumberFormatException ignored)
                {
                    // too long to be a seed, keep scanning
                }
            }
            else
            {
                index++;
            }
        }

        return value;
    }

    private static Long readSeedFile()
    {
        File file = new File(Minecraft.getMinecraft().mcDataDir, "config/journeymap-seed.txt");
        if (!file.isFile())
        {
            return null;
        }

        BufferedReader reader = null;
        try
        {
            reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"));
            String line = reader.readLine();
            if (line != null)
            {
                Long value = Long.parseLong(line.trim());
                cached = value;
                return value;
            }
        }
        catch (Exception e)
        {
            Journeymap.getLogger().warn("Could not read journeymap-seed.txt: {}", e.toString());
        }
        finally
        {
            if (reader != null)
            {
                try
                {
                    reader.close();
                }
                catch (Exception ignored)
                {
                }
            }
        }

        return null;
    }
}
