/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.util.ArrayList;
import java.util.List;

import journeymap.client.forge.helper.ForgeHelper;
import journeymap.client.render.draw.DrawUtil;
import journeymap.client.ui.component.Button;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import org.lwjgl.input.Keyboard;

/**
 * [zhenzi] Tiny right-click context menu for the fullscreen map.
 * <p>
 * The caller supplies the entries (label + action) on every open, so the same menu can host map
 * actions, waypoint actions and structure searches. Clicking outside closes it and the click is
 * swallowed so it can not reach the map layers underneath.
 */
public class ContextMenu
{
    public interface MenuAction
    {
        String getLabel();

        void run();
    }

    private static final int ROW_HEIGHT = 20;
    private static final int PAD = 4;
    private static final int GAP = 2;
    private static final int MIN_WIDTH = 140;
    private static final int COLOR_FRAME = 0xA0A0A0;
    private static final int COLOR_BG = 0x000000;
    private static final int BG_ALPHA = 220;

    private final Minecraft mc;
    private final FontRenderer fr;
    private final List<Button> buttons = new ArrayList<Button>();
    private final List<MenuAction> actions = new ArrayList<MenuAction>();

    private boolean open;
    private int x, y, width, height;

    public ContextMenu()
    {
        this.mc = ForgeHelper.INSTANCE.getClient();
        this.fr = ForgeHelper.INSTANCE.getFontRenderer();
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
    public void open(int mouseX, int mouseY, int screenWidth, int screenHeight, List<MenuAction> entries)
    {
        buttons.clear();
        actions.clear();

        int labelWidth = MIN_WIDTH;

        for (MenuAction action : entries)
        {
            Button button = new Button(action.getLabel());
            labelWidth = Math.max(labelWidth, button.getFitWidth(fr));
            buttons.add(button);
            actions.add(action);
        }

        this.width = labelWidth + (PAD * 2);
        this.height = (ROW_HEIGHT * buttons.size()) + (PAD * 2) + (GAP * Math.max(0, buttons.size() - 1));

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

        for (int i = 0; i < buttons.size(); i++)
        {
            Button button = buttons.get(i);
            button.setWidth(innerWidth);
            button.setHeight(ROW_HEIGHT);
            button.setPosition(this.x + PAD, this.y + PAD + (i * (ROW_HEIGHT + GAP)));
        }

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

        for (Button button : buttons)
        {
            button.drawButton(mc, mouseX, mouseY);
        }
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

        for (int i = 0; i < buttons.size(); i++)
        {
            if (buttons.get(i).mousePressed(mc, mouseX, mouseY))
            {
                MenuAction action = actions.get(i);
                close();
                action.run();
                return true;
            }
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
}
