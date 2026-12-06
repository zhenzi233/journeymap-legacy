/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.util.List;

import journeymap.client.Constants;
import journeymap.client.render.draw.DrawUtil;
import journeymap.client.ui.component.Button;
import journeymap.client.ui.component.JmUI;
import org.lwjgl.input.Mouse;

/**
 * [zhenzi] Structure panel for the fullscreen map.
 * <p>
 * Lists every structure kind of {@link StructureCatalog}, greying out the ones without a finder,
 * and runs the search of the picked entry through {@link StructureSearch} (chat line plus a
 * coloured waypoint, same as the old right-click entries). The bottom row carries the search
 * radius, which future radius based finders (mineshaft, dungeons) read from
 * {@link StructureSearch#radiusChunks()}.
 */
public class StructurePanel extends JmUI
{
    private static final int ROW_HEIGHT = 18;
    private static final int LIST_MAX_WIDTH = 460;

    private final List<StructureCatalog.Kind> kinds = StructureCatalog.all();
    private Button buttonRadius;
    private Button buttonClose;
    private int scrollRow;

    public StructurePanel(JmUI returnDisplay)
    {
        super(Constants.getString("jm.fullscreen.structures.title"), returnDisplay);
    }

    @Override
    public void initGui()
    {
        buttonList.clear();

        buttonRadius = new Button(radiusLabel());
        buttonRadius.setTooltip(Constants.getString("jm.fullscreen.structures.radius.tooltip"));
        buttonClose = new Button(Constants.getString("jm.common.close"));

        buttonList.add(buttonRadius);
        buttonList.add(buttonClose);
    }

    private String radiusLabel()
    {
        return Constants.getString("jm.fullscreen.structures.radius", StructureSearch.radiusChunks());
    }

    @Override
    protected void layoutButtons()
    {
        if (buttonRadius == null || buttonClose == null)
        {
            return;
        }

        buttonRadius.displayString = radiusLabel();
        buttonRadius.fitWidth(getFontRenderer());
        buttonClose.fitWidth(getFontRenderer());

        int gap = 6;
        int total = buttonRadius.getWidth() + gap + buttonClose.getWidth();
        int x = (width - total) / 2;
        int y = height - 34;

        buttonRadius.setPosition(x, y);
        buttonClose.setPosition(x + buttonRadius.getWidth() + gap, y);
    }

    // ---------------------------------------------------------------- geometry

    private int listWidth()
    {
        return Math.min(LIST_MAX_WIDTH, width - 40);
    }

    private int listLeft()
    {
        return (width - listWidth()) / 2;
    }

    private int listTop()
    {
        return headerHeight + 10;
    }

    private int listBottom()
    {
        return height - 46;
    }

    private int visibleRows()
    {
        return Math.max(1, (listBottom() - listTop()) / ROW_HEIGHT);
    }

    private int maxScroll()
    {
        return Math.max(0, kinds.size() - visibleRows());
    }

    private int rowAt(int mouseX, int mouseY)
    {
        int left = listLeft();
        int right = left + listWidth();
        if (mouseX < left || mouseX >= right)
        {
            return -1;
        }

        int index = scrollRow + (mouseY - listTop()) / ROW_HEIGHT;
        if (mouseY < listTop() || mouseY >= listBottom() || index < 0 || index >= kinds.size())
        {
            return -1;
        }
        return index;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void drawScreen(int mouseX, int mouseY, float partial)
    {
        if (buttonList.isEmpty() || buttonRadius == null)
        {
            initGui();
        }

        super.drawScreen(mouseX, mouseY, partial);
        drawList(mouseX, mouseY);
    }

    private void drawList(int mouseX, int mouseY)
    {
        int left = listLeft();
        int width = listWidth();
        int top = listTop();
        int bottom = listBottom();
        int hovered = rowAt(mouseX, mouseY);

        // frame
        DrawUtil.drawRectangle(left - 3, top - 3, width + 6, (bottom - top) + 6, 0x000000, 90);

        for (int i = scrollRow; i < kinds.size(); i++)
        {
            int y = top + (i - scrollRow) * ROW_HEIGHT;
            if (y + ROW_HEIGHT > bottom)
            {
                break;
            }

            StructureCatalog.Kind kind = kinds.get(i);

            if (i == hovered)
            {
                DrawUtil.drawRectangle(left, y, width, ROW_HEIGHT - 1, 0xFFFFFF, 40);
            }

            // type colour swatch, same palette the Chunkbase companion uses
            DrawUtil.drawRectangle(left + 4, y + 5, 8, 8, kind.color, 255);
            DrawUtil.drawRectangle(left + 4, y + 5, 8, 1, 0x000000, 120);

            int textColor = kind.supported ? 0xFFFFFF : 0x8B8B8B;
            fontRendererObj.drawStringWithShadow(kind.getName(), left + 18, y + 5, textColor);

            String tag = Constants.getString(kind.supported
                    ? "jm.fullscreen.structures.supported"
                    : "jm.fullscreen.structures.unsupported");
            int tagWidth = fontRendererObj.getStringWidth(tag);
            fontRendererObj.drawStringWithShadow(tag, left + width - tagWidth - 6, y + 5,
                    kind.supported ? 0x55FF55 : 0x777777);
        }

        String count = Constants.getString("jm.fullscreen.structures.count",
                StructureCatalog.supportedCount(), kinds.size());
        int countWidth = fontRendererObj.getStringWidth(count);
        fontRendererObj.drawStringWithShadow(count, left + width - countWidth, top - 12, 0xB0B0B0);

        if (maxScroll() > 0)
        {
            String more = Constants.getString("jm.fullscreen.structures.scroll_hint");
            int hintWidth = fontRendererObj.getStringWidth(more);
            fontRendererObj.drawStringWithShadow(more, left + (width - hintWidth) / 2, bottom - 10, 0x909090);
        }
    }

    // ---------------------------------------------------------------- input

    @Override
    public void handleMouseInput()
    {
        super.handleMouseInput();

        int wheel = Mouse.getEventDWheel();
        if (wheel != 0)
        {
            scrollRow = clamp(scrollRow - Integer.signum(wheel) * 2, 0, maxScroll());
        }
    }

    private static int clamp(int value, int min, int max)
    {
        return value < min ? min : (value > max ? max : value);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton)
    {
        int index = mouseButton == 0 ? rowAt(mouseX, mouseY) : -1;
        if (index < 0)
        {
            super.mouseClicked(mouseX, mouseY, mouseButton);
            return;
        }

        StructureCatalog.Kind kind = kinds.get(index);
        if (!kind.supported)
        {
            // greyed out entries only explain themselves; keep the panel open
            StructureSearch.run(kind);
            return;
        }

        StructureSearch.run(kind);
        closeAndReturn();
    }

    @Override
    protected void actionPerformed(net.minecraft.client.gui.GuiButton button)
    {
        if (button == buttonRadius)
        {
            StructureSearch.cycleRadius();
            return;
        }

        super.actionPerformed(button);
    }
}
