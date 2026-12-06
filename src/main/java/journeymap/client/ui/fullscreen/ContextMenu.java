/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import journeymap.client.Constants;
import journeymap.client.forge.helper.ForgeHelper;
import journeymap.client.render.draw.DrawUtil;
import journeymap.client.ui.component.Button;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import org.lwjgl.input.Keyboard;

/**
 * [zhenzi] Tiny right-click context menu for the fullscreen map.
 * <p>
 * Only two actions: teleport the player to the clicked block, or create a waypoint there.
 * Clicking anywhere outside the menu closes it, and that click is swallowed so it can not
 * reach the map layers underneath.
 */
public class ContextMenu
{
    private static final int ROW_HEIGHT = 20;
    private static final int PAD = 4;
    private static final int GAP = 2;
    private static final int MIN_WIDTH = 120;
    private static final int COLOR_FRAME = 0xA0A0A0;
    private static final int COLOR_BG = 0x000000;
    private static final int BG_ALPHA = 220;

    private final Minecraft mc;
    private final FontRenderer fr;
    private final Listener listener;
    private final Button teleportButton;
    private final Button waypointButton;

    private boolean open;
    private int x, y, width, height;
    private int targetX, targetY, targetZ, targetDimension;

    public ContextMenu(Listener listener)
    {
        this.listener = listener;
        this.mc = ForgeHelper.INSTANCE.getClient();
        this.fr = ForgeHelper.INSTANCE.getFontRenderer();
        this.teleportButton = new Button(Constants.getString("jm.fullscreen.context.teleport"));
        this.waypointButton = new Button(Constants.getString("jm.fullscreen.context.waypoint"));
    }

    public boolean isOpen()
    {
        return open;
    }

    public void close()
    {
        open = false;
    }

    /**
     * Opens the menu at the given mouse position, clamped to stay on screen.
     */
    public void open(int mouseX, int mouseY, int targetX, int targetY, int targetZ, int dimension, int screenWidth, int screenHeight)
    {
        this.targetX = targetX;
        this.targetY = targetY;
        this.targetZ = targetZ;
        this.targetDimension = dimension;

        int labelWidth = Math.max(teleportButton.getFitWidth(fr), waypointButton.getFitWidth(fr));
        this.width = Math.max(MIN_WIDTH, labelWidth + (PAD * 2));
        this.height = (ROW_HEIGHT * 2) + (PAD * 2) + GAP;

        this.x = mouseX;
        this.y = mouseY;
        if (this.x + this.width > screenWidth)
        {
            this.x = screenWidth - this.width;
        }
        if (this.y + this.height > screenHeight)
        {
            this.y = screenHeight - this.height;
        }
        this.x = Math.max(0, this.x);
        this.y = Math.max(0, this.y);

        int innerWidth = this.width - (PAD * 2);
        teleportButton.setWidth(innerWidth);
        teleportButton.setHeight(ROW_HEIGHT);
        teleportButton.setPosition(this.x + PAD, this.y + PAD);

        waypointButton.setWidth(innerWidth);
        waypointButton.setHeight(ROW_HEIGHT);
        waypointButton.setPosition(this.x + PAD, this.y + PAD + ROW_HEIGHT + GAP);

        this.open = true;
    }

    public void draw(int mouseX, int mouseY)
    {
        if (!open)
        {
            return;
        }

        DrawUtil.drawRectangle(x - 1, y - 1, width + 2, height + 2, COLOR_FRAME, 255);
        DrawUtil.drawRectangle(x, y, width, height, COLOR_BG, BG_ALPHA);

        teleportButton.drawButton(mc, mouseX, mouseY);
        waypointButton.drawButton(mc, mouseX, mouseY);
    }

    /**
     * @return true when the click belonged to this menu (inside or outside, either way it is consumed).
     */
    public boolean mouseClicked(int mouseX, int mouseY, int mouseButton)
    {
        if (!open)
        {
            return false;
        }

        boolean inside = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        if (!inside)
        {
            close();
            return true;
        }

        if (mouseButton != 0)
        {
            return true;
        }

        if (teleportButton.mousePressed(mc, mouseX, mouseY))
        {
            close();
            listener.onTeleport(targetX, targetY, targetZ);
            return true;
        }

        if (waypointButton.mousePressed(mc, mouseX, mouseY))
        {
            close();
            listener.onCreateWaypoint(targetX, targetY, targetZ, targetDimension);
            return true;
        }

        return true;
    }

    public boolean keyTyped(char character, int keyCode)
    {
        if (!open)
        {
            return false;
        }

        if (keyCode == Keyboard.KEY_ESCAPE)
        {
            close();
            return true;
        }

        return false;
    }

    public interface Listener
    {
        void onTeleport(int blockX, int blockY, int blockZ);

        void onCreateWaypoint(int blockX, int blockY, int blockZ, int dimension);
    }
}
