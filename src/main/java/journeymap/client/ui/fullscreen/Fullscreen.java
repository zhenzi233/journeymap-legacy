/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;


import journeymap.client.Constants;
import journeymap.client.JourneymapClient;
import journeymap.client.data.WaypointsData;
import journeymap.client.feature.Feature;
import journeymap.client.feature.FeatureManager;
import journeymap.client.forge.helper.ForgeHelper;
import journeymap.client.io.ThemeFileHandler;
import journeymap.client.log.ChatLog;
import journeymap.client.log.LogFormatter;
import journeymap.client.log.StatTimer;
import journeymap.client.model.BlockCoordIntPair;
import journeymap.client.model.MapState;
import journeymap.client.model.MapType;
import journeymap.client.model.Waypoint;
import journeymap.client.properties.FullMapProperties;
import journeymap.client.properties.MiniMapProperties;
import journeymap.client.render.draw.DrawUtil;
import journeymap.client.render.draw.RadarDrawStepFactory;
import journeymap.client.render.draw.WaypointDrawStepFactory;
import journeymap.client.render.map.GridRenderer;
import journeymap.client.render.map.Tile;
import journeymap.client.render.texture.TextureCache;
import journeymap.client.ui.UIManager;
import journeymap.client.ui.component.Button;
import journeymap.client.ui.component.ButtonList;
import journeymap.client.ui.component.JmUI;
import journeymap.client.ui.component.OnOffButton;
import journeymap.client.ui.dialog.FullscreenActions;
import journeymap.client.ui.fullscreen.layer.LayerDelegate;
import journeymap.client.ui.minimap.Shape;
import journeymap.client.ui.option.LocationFormat;
import journeymap.client.ui.theme.Theme;
import journeymap.client.ui.theme.ThemeButton;
import journeymap.client.ui.theme.ThemeToggle;
import journeymap.client.ui.theme.ThemeToolbar;
import journeymap.client.waypoint.WaypointStore;
import journeymap.common.Journeymap;
import journeymap.common.version.VersionCheck;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.MathHelper;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.Logger;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Displays the map as a full-screen overlay in-game.
 *
 * @author techbrew
 */
public class Fullscreen extends JmUI
{
    final static MapState state = new MapState();
    final static GridRenderer gridRenderer = new GridRenderer();
    final WaypointDrawStepFactory waypointRenderer = new WaypointDrawStepFactory();
    final RadarDrawStepFactory radarRenderer = new RadarDrawStepFactory();
    final LayerDelegate layerDelegate = new LayerDelegate();
    FullMapProperties fullMapProperties = JourneymapClient.getFullMapProperties();
    boolean firstLayoutPass = true;
    boolean hideOptionsToolbar = false;
    Boolean isScrolling = false;
    int msx, msy, mx, my;
    Logger logger = Journeymap.getLogger();
    MapChat chat;
    ContextMenu contextMenu;
    ThemeButton buttonFollow, buttonZoomIn, buttonZoomOut, buttonDay, buttonNight, buttonCaves;
    ThemeToggle buttonTopo;
    ThemeButton buttonAlert, buttonOptions, buttonActions, buttonClose;
    ThemeButton buttonTheme, buttonWaypointManager;
    ThemeButton buttonMobs, buttonAnimals, buttonPets, buttonVillagers, buttonPlayers, buttonGrid;
    ThemeToolbar mapTypeToolbar, optionsToolbar, menuToolbar, zoomToolbar;//, northEastToolbar;
    Integer bgColor = 0x222222;
    Integer statusForegroundColor;
    Integer statusBackgroundColor;
    int statusForegroundAlpha;
    int statusBackgroundAlpha;
    StatTimer drawScreenTimer = StatTimer.get("Fullscreen.drawScreen");
    StatTimer drawMapTimer = StatTimer.get("Fullscreen.drawScreen.drawMap", 50);
    StatTimer drawMapTimerWithRefresh = StatTimer.get("Fullscreen.drawMap+refreshState", 5);
    LocationFormat locationFormat = new LocationFormat();

    /**
     * Default constructor
     */
    public Fullscreen()
    {
        super(null);
        mc = ForgeHelper.INSTANCE.getClient();
        fullMapProperties = JourneymapClient.getFullMapProperties();
        state.refresh(mc, mc.thePlayer, fullMapProperties);
        boolean showCaves = state.isCaveMappingAllowed() && fullMapProperties.showCaves.get();
        gridRenderer.setContext(state.getWorldDir(), state.getMapType(showCaves));
        gridRenderer.setZoom(fullMapProperties.zoomLevel.get());
        contextMenu = new ContextMenu();
    }

    public static synchronized MapState state()
    {
        return state;
    }

    public void reset()
    {
        state.requireRefresh();
        gridRenderer.clear();
        buttonList.clear();
    }

    @Override
    public void initGui()
    {
        if (contextMenu != null)
        {
            contextMenu.close();
        }
        fullMapProperties = JourneymapClient.getFullMapProperties();
        Keyboard.enableRepeatEvents(true);

        // When switching dimensions, reset grid
        if (state.getCurrentMapType().dimension != mc.thePlayer.dimension)
        {
            gridRenderer.clear();
        }

        initButtons();

        // Check for first-time use
        if (!JourneymapClient.getCoreProperties().splashViewed.get().equals(Journeymap.JM_VERSION.toString()))
        {
            UIManager.getInstance().openSplash(this);
        }
    }

    @Override
    public void drawScreen(int width, int height, float f)
    {
        try
        {
            drawBackground(0); // drawBackground
            drawMap();

            drawScreenTimer.start();

            layoutButtons();

            List<String> tooltip = null;

            if (firstLayoutPass)
            {
                layoutButtons();
                firstLayoutPass = false;
            }
            else
            {
                for (int k = 0; k < this.buttonList.size(); ++k)
                {
                    GuiButton guibutton = (GuiButton) this.buttonList.get(k);
                    guibutton.drawButton(this.mc, width, height);
                    if (tooltip == null)
                    {
                        if (guibutton instanceof Button)
                        {
                            Button button = (Button) guibutton;
                            if (button.mouseOver(mx, my))
                            {
                                tooltip = button.getTooltip();
                            }
                        }
                    }
                }
            }

            if (chat != null)
            {
                chat.drawScreen(width, height, f);
            }

            if (tooltip != null && !tooltip.isEmpty())
            {
                drawHoveringText(tooltip, mx, my, getFontRenderer());
                RenderHelper.disableStandardItemLighting();
            }

            // [zhenzi] right-click menu is drawn on top of everything else
            if (contextMenu != null)
            {
                contextMenu.draw(mx, my);
            }

        }
        catch (Throwable e)
        {
            logger.error("Unexpected exception in jm.fullscreen.drawScreen(): {}", LogFormatter.toString(e));
            UIManager.getInstance().closeAll();
        }
        finally
        {
            drawScreenTimer.stop();
        }
    }

    @Override
    protected void actionPerformed(GuiButton guibutton)
    { // actionPerformed

        if (guibutton instanceof ThemeToolbar)
        {
            return;
        }

        if (guibutton instanceof OnOffButton)
        {
            ((OnOffButton) guibutton).toggle();
        }

        if (optionsToolbar.contains(guibutton))
        {
            refreshState();
        }
    }

    @Override
    public void setWorldAndResolution(Minecraft minecraft, int width, int height)
    {
        super.setWorldAndResolution(minecraft, width, height);
        state.requireRefresh();

        if (chat == null)
        {
            chat = new MapChat("", true);
        }
        if (chat != null)
        {
            chat.setWorldAndResolution(minecraft, width, height);
        }

        initGui();

        drawMap();
    }

    /**
     * Set up UI buttons.
     */
    void initButtons()
    {
        if (buttonList.isEmpty())
        {
            firstLayoutPass = true;
            hideOptionsToolbar = false;
            Theme theme = ThemeFileHandler.getCurrentTheme();
            MapType mapType = state.getCurrentMapType();
            int id = 0;

            // UI Colors
            bgColor = Theme.getColor(theme.fullscreen.mapBackgroundColor);
            statusForegroundColor = Theme.getColor(theme.fullscreen.statusLabel.foregroundColor);
            statusForegroundAlpha = theme.fullscreen.statusLabel.foregroundAlpha;
            statusBackgroundColor = Theme.getColor(theme.fullscreen.statusLabel.backgroundColor);
            statusBackgroundAlpha = theme.fullscreen.statusLabel.backgroundAlpha;

            // Day Toggle
            buttonDay = new ThemeToggle(theme, "jm.fullscreen.map_day", "day", null, null);
            buttonDay.setToggled(mapType.isDay(), false);
            buttonDay.addToggleListener(new OnOffButton.ToggleListener()
            {
                @Override
                public boolean onToggle(OnOffButton button, boolean toggled)
                {
                    if (toggled)
                    {
                        state.setMapType(MapType.Name.day);
                        buttonNight.setToggled(false);
                        buttonTopo.setToggled(false);
                        if (state.isUnderground())
                        {
                            buttonCaves.setToggled(false);
                        }
                        state.requireRefresh();
                    }
                    else if (state.getCurrentMapType().isDay())
                    {
                        return false;
                    }
                    return true;
                }
            });

            // Night Toggle
            buttonNight = new ThemeToggle(theme, "jm.fullscreen.map_night", "night");
            buttonNight.setToggled(mapType.isNight(), false);
            buttonNight.addToggleListener(new OnOffButton.ToggleListener()
            {
                @Override
                public boolean onToggle(OnOffButton button, boolean toggled)
                {
                    if (toggled)
                    {
                        state.setMapType(MapType.night(state.getCurrentMapType().dimension));
                        buttonDay.setToggled(false);
                        buttonTopo.setToggled(false);
                        if (state.isUnderground())
                        {
                            buttonCaves.setToggled(false);
                        }
                        state.requireRefresh();
                    }
                    else if (state.getCurrentMapType().isNight())
                    {
                        return false;
                    }
                    return true;
                }
            });

            // Caves Toggle
            buttonCaves = new ThemeToggle(theme, "jm.fullscreen.map_caves", "caves", fullMapProperties, fullMapProperties.showCaves);
            buttonCaves.setDrawButton(state.isCaveMappingAllowed());
            buttonCaves.addToggleListener(new OnOffButton.ToggleListener()
            {
                @Override
                public boolean onToggle(OnOffButton button, boolean toggled)
                {
                    MapType newMapType = state.getMapType(toggled);
                    buttonDay.setToggled(newMapType.isDay(), false);
                    buttonNight.setToggled(newMapType.isNight(), false);
                    buttonTopo.setToggled(newMapType.isTopo(), false);
                    state.requireRefresh();
                    return true;
                }
            });

            // Topo Toggle
            buttonTopo = new ThemeToggle(theme, "jm.fullscreen.map_topo", "topo");
            buttonTopo.setToggled(mapType.isTopo(), false);
            buttonTopo.setDrawButton(!ForgeHelper.INSTANCE.hasNoSky(mc.theWorld));
            buttonTopo.addToggleListener(new OnOffButton.ToggleListener()
            {
                @Override
                public boolean onToggle(OnOffButton button, boolean toggled)
                {
                    if (toggled)
                    {
                        state.setMapType(MapType.topo(state.getCurrentMapType().dimension));
                        buttonDay.setToggled(false);
                        buttonNight.setToggled(false);
                        if (state.isUnderground())
                        {
                            buttonCaves.setToggled(false);
                        }
                        state.requireRefresh();
                    }
                    else if (state.getCurrentMapType().isTopo())
                    {
                        return false;
                    }
                    return true;
                }
            });

            // Follow
            buttonFollow = new ThemeButton(theme, "jm.fullscreen.follow", "follow");
            buttonFollow.addToggleListener(new OnOffButton.ToggleListener()
            {
                @Override
                public boolean onToggle(OnOffButton button, boolean toggled)
                {
                    toggleFollow();
                    return true;
                }
            });

            // Zoom In
            buttonZoomIn = new ThemeButton(theme, "jm.fullscreen.zoom_in", "zoomin");
            buttonZoomIn.setEnabled(fullMapProperties.zoomLevel.get() < state.maxZoom);
            buttonZoomIn.addToggleListener(new OnOffButton.ToggleListener()
            {
                @Override
                public boolean onToggle(OnOffButton button, boolean toggled)
                {
                    zoomIn();
                    return true;
                }
            });

            // Zoom Out
            buttonZoomOut = new ThemeButton(theme, "jm.fullscreen.zoom_out", "zoomout");
            buttonZoomOut.setEnabled(fullMapProperties.zoomLevel.get() > state.minZoom);
            buttonZoomOut.addToggleListener(new OnOffButton.ToggleListener()
            {
                @Override
                public boolean onToggle(OnOffButton button, boolean toggled)
                {
                    zoomOut();
                    return true;
                }
            });

            // Waypoints
            buttonWaypointManager = new ThemeButton(theme, "jm.waypoint.waypoints", "waypoints");
            buttonWaypointManager.setDrawButton(WaypointsData.isManagerEnabled());
            buttonWaypointManager.addToggleListener(new OnOffButton.ToggleListener()
            {
                @Override
                public boolean onToggle(OnOffButton button, boolean toggled)
                {
                    UIManager.getInstance().openWaypointManager(null, Fullscreen.this);
                    return true;
                }
            });

            // Waypoints
            buttonTheme = new ThemeButton(theme, "jm.common.ui_theme", "theme");
            buttonTheme.addToggleListener(new OnOffButton.ToggleListener()
            {
                @Override
                public boolean onToggle(OnOffButton button, boolean toggled)
                {
                    ThemeFileHandler.loadNextTheme();
                    UIManager.getInstance().getMiniMap().reset();
                    buttonList.clear();
                    return false;
                }
            });

            String[] tooltips = new String[]{
                    EnumChatFormatting.ITALIC + Constants.getString("jm.common.ui_theme_name", theme.name),
                    EnumChatFormatting.ITALIC + Constants.getString("jm.common.ui_theme_author", theme.author)
            };
            buttonTheme.setAdditionalTooltips(Arrays.asList(tooltips));

            // Options
            buttonOptions = new ThemeButton(theme, "jm.common.options", "options");
            buttonOptions.addToggleListener(new OnOffButton.ToggleListener()
            {
                @Override
                public boolean onToggle(OnOffButton button, boolean toggled)
                {
                    try
                    {
                        UIManager.getInstance().openOptionsManager();
                        return true;
                    }
                    catch (Exception e)
                    {
                        e.printStackTrace();
                        return false;
                    }
                }
            });

            // Actions
            buttonActions = new ThemeButton(theme, "jm.common.actions", "actions");
            buttonActions.addToggleListener(new OnOffButton.ToggleListener()
            {
                @Override
                public boolean onToggle(OnOffButton button, boolean toggled)
                {
                    UIManager.getInstance().openMapActions();
                    return true;
                }
            });

            // Version Check Alert
            String versionAvailable = Constants.getString("jm.common.new_version_available", VersionCheck.getVersionAvailable());
            buttonAlert = new ThemeToggle(theme, versionAvailable, versionAvailable, "alert");
            buttonAlert.setDrawButton(VersionCheck.getVersionIsChecked() && !VersionCheck.getVersionIsCurrent());
            buttonAlert.setToggled(true);
            buttonAlert.addToggleListener(new OnOffButton.ToggleListener()
            {
                @Override
                public boolean onToggle(OnOffButton button, boolean toggled)
                {
                    FullscreenActions.launchDownloadWebsite();
                    buttonAlert.setDrawButton(false);
                    return true;
                }
            });

            // Close
            buttonClose = new ThemeButton(theme, "jm.common.close", "close");
            buttonClose.addToggleListener(new OnOffButton.ToggleListener()
            {
                @Override
                public boolean onToggle(OnOffButton button, boolean toggled)
                {
                    UIManager.getInstance().closeAll();
                    return true;
                }
            });

            buttonMobs = new ThemeToggle(theme, "jm.common.show_mobs", "monsters", fullMapProperties, fullMapProperties.showMobs);
            buttonMobs.setDrawButton(FeatureManager.isAllowed(Feature.RadarMobs));

            buttonAnimals = new ThemeToggle(theme, "jm.common.show_animals", "animals", fullMapProperties, fullMapProperties.showAnimals);
            buttonAnimals.setDrawButton(FeatureManager.isAllowed(Feature.RadarAnimals));

            buttonPets = new ThemeToggle(theme, "jm.common.show_pets", "pets", fullMapProperties, fullMapProperties.showPets);
            buttonPets.setDrawButton(FeatureManager.isAllowed(Feature.RadarAnimals));

            buttonVillagers = new ThemeToggle(theme, "jm.common.show_villagers", "villagers", fullMapProperties, fullMapProperties.showVillagers);
            buttonVillagers.setDrawButton(FeatureManager.isAllowed(Feature.RadarVillagers));

            buttonPlayers = new ThemeToggle(theme, "jm.common.show_players", "players", fullMapProperties, fullMapProperties.showPlayers);
            buttonPlayers.setDrawButton(!mc.isSingleplayer() && FeatureManager.isAllowed(Feature.RadarPlayers));

            buttonGrid = new ThemeToggle(theme, "jm.common.show_grid", "grid", fullMapProperties, fullMapProperties.showGrid);
            buttonGrid.setTooltip(EnumChatFormatting.GRAY.toString() + Constants.getString("jm.common.show_grid_shift.tooltip"));
            buttonGrid.addToggleListener(new OnOffButton.ToggleListener()
            {
                @Override
                public boolean onToggle(OnOffButton button, boolean toggled)
                {
                    boolean shiftDown = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
                    if (shiftDown)
                    {
                        UIManager.getInstance().openGridEditor(Fullscreen.this);
                        buttonGrid.setPropertyValue(true);
                        return false;
                    }
                    return true;
                }
            });

            // Toolbars
            mapTypeToolbar = new ThemeToolbar(theme, buttonCaves, buttonTopo, buttonNight, buttonDay);
            mapTypeToolbar.addAllButtons(this);

            optionsToolbar = new ThemeToolbar(theme, buttonMobs, buttonAnimals, buttonPets, buttonVillagers, buttonPlayers, buttonGrid);
            optionsToolbar.addAllButtons(this);

            menuToolbar = new ThemeToolbar(theme, buttonWaypointManager, buttonTheme, buttonOptions, buttonActions);
            menuToolbar.addAllButtons(this);

            zoomToolbar = new ThemeToolbar(theme, buttonFollow, buttonZoomIn, buttonZoomOut);
            zoomToolbar.setLayout(ButtonList.Layout.Vertical, ButtonList.Direction.LeftToRight);
            zoomToolbar.addAllButtons(this);

            // Buttons not in toolbars
            buttonList.add(buttonAlert);
            buttonList.add(buttonClose);
        }
    }

    /**
     * Center buttons in UI.
     */
    @Override
    protected void layoutButtons()
    {
        // Check to see whether theme button texture ids still valid
        if (!buttonDay.hasValidTextures())
        {
            buttonList.clear();
        }

        if (buttonList.isEmpty())
        {
            initButtons();
        }

        // Update toggles
        boolean isSky = !ForgeHelper.INSTANCE.hasNoSky(mc.theWorld);
        buttonDay.setEnabled(isSky);
        buttonNight.setEnabled(isSky);
        buttonCaves.setEnabled(isSky && state.isUnderground() && state.isCaveMappingAllowed());
        buttonFollow.setEnabled(!state.follow.get());

        int padding = mapTypeToolbar.getToolbarSpec().padding;

        zoomToolbar.layoutCenteredVertical(zoomToolbar.getHMargin(), height / 2, true, padding);

        int topY = mapTypeToolbar.getVMargin();

        int margin = mapTypeToolbar.getHMargin();

        layoutToolbars(margin, topY, padding, hideOptionsToolbar);
        buttonClose.leftOf(width - zoomToolbar.getHMargin()).below(mapTypeToolbar.getVMargin());
        buttonAlert.leftOf(width - zoomToolbar.getHMargin()).below(buttonClose, padding);

        if (!hideOptionsToolbar)
        {
            if (menuToolbar.getRightX() + margin >= buttonClose.getX())
            {
                //optionsToolbar.setDrawToolbar(false);
                hideOptionsToolbar = true;
                layoutToolbars(margin, topY, padding, hideOptionsToolbar);
            }
        }

        if (hideOptionsToolbar)
        {
            buttonAlert.setX(buttonOptions.getX());
            buttonClose.setX(buttonOptions.getX());
        }

    }

    protected void layoutToolbars(int margin, int topY, int padding, boolean hideOptionsToolbar)
    {
        if (hideOptionsToolbar)
        {

            int toolbarsWidth = mapTypeToolbar.getWidth() + optionsToolbar.getWidth() + margin + padding;
            int startX = (width - toolbarsWidth) / 2;

            mapTypeToolbar.layoutHorizontal(startX + mapTypeToolbar.getWidth(), topY, false, padding);
            optionsToolbar.layoutHorizontal(mapTypeToolbar.getRightX() + margin, topY, true, padding);

            menuToolbar.layoutCenteredVertical(width - menuToolbar.getWidth(), height / 2, true, padding);

        }
        else
        {
            optionsToolbar.layoutCenteredHorizontal((width / 2), topY, true, padding);
            mapTypeToolbar.layoutHorizontal(optionsToolbar.getX() - margin, topY, false, padding);
            menuToolbar.layoutHorizontal(optionsToolbar.getRightX() + margin, topY, true, padding);
        }
    }

    @Override
    public void handleMouseInput()
    { // handleMouseInput

        if (chat != null && !chat.isHidden())
        {
            chat.handleMouseInput();
            //return;
        }

        // Scale mouse position to Gui Scale coords
        mx = (Mouse.getEventX() * width) / mc.displayWidth;
        my = height - (Mouse.getEventY() * height) / mc.displayHeight - 1;

        // [zhenzi] swallow the wheel while the context menu is open, zooming under a menu is confusing
        if (contextMenu != null && contextMenu.isOpen() && Mouse.getEventDWheel() != 0)
        {
            return;
        }

        if (Mouse.getEventButtonState())
        {
            mouseClicked(mx, my, Mouse.getEventButton());
        }
        else
        {
            int wheel = Mouse.getEventDWheel();
            if (wheel > 0)
            {
                zoomIn();
            }
            else
            {
                if (wheel < 0)
                {
                    zoomOut();
                }
                else
                {
                    mouseMovedOrUp(mx, my, Mouse.getEventButton());
                }
            }
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton)
    {
        // [zhenzi] an open context menu has first claim on every click, inside or outside of it
        if (contextMenu != null && contextMenu.isOpen())
        {
            if (contextMenu.mouseClicked(mouseX, mouseY, mouseButton))
            {
                return;
            }
        }

        if (chat != null && !chat.isHidden())
        {
            chat.mouseClicked(mouseX, mouseY, mouseButton);
        }

        super.mouseClicked(mouseX, mouseY, mouseButton);

        // Bail if over a button
        if (isMouseOverButton(mouseX, mouseY))
        {
            return;
        }

        // [zhenzi] right click opens the small context menu instead of falling through to the layers
        if (mouseButton == 1 && (chat == null || chat.isHidden()))
        {
            BlockCoordIntPair rightClicked = gridRenderer.getBlockUnderMouse(Mouse.getEventX(), Mouse.getEventY(), mc.displayWidth, mc.displayHeight);
            if (rightClicked != null)
            {
                openContextMenu(mouseX, mouseY, rightClicked);
                return;
            }
        }

        // Invoke layer delegate
        BlockCoordIntPair blockCoord = gridRenderer.getBlockUnderMouse(Mouse.getEventX(), Mouse.getEventY(), mc.displayWidth, mc.displayHeight);
        layerDelegate.onMouseClicked(mc, Mouse.getEventX(), Mouse.getEventY(), gridRenderer.getWidth(), gridRenderer.getHeight(), blockCoord, mouseButton);
    }

    /**
     * [zhenzi] Opens the right-click menu for the block under the cursor.
     */
    private void openContextMenu(int mouseX, int mouseY, BlockCoordIntPair blockCoord)
    {
        final int dimension = mc.thePlayer == null ? 0 : mc.thePlayer.dimension;
        final int blockX = blockCoord.x;
        final int blockZ = blockCoord.z;
        final int blockY = getSurfaceY(blockX, blockZ);

        List<ContextMenu.MenuAction> entries = new ArrayList<ContextMenu.MenuAction>();

        entries.add(new SimpleMenuAction(Constants.getString("jm.fullscreen.context.teleport"), new Runnable()
        {
            @Override
            public void run()
            {
                teleportPlayer(blockX, blockY, blockZ);
            }
        }));

        entries.add(new SimpleMenuAction(Constants.getString("jm.fullscreen.context.waypoint"), new Runnable()
        {
            @Override
            public void run()
            {
                Waypoint waypoint = Waypoint.at(blockX, blockY, blockZ, Waypoint.Type.Normal, dimension);
                UIManager.getInstance().openWaypointEditor(waypoint, true, new Fullscreen());
            }
        }));

        entries.add(new SimpleMenuAction(Constants.getString("jm.fullscreen.context.find_stronghold"), new Runnable()
        {
            @Override
            public void run()
            {
                findStructure(StructureFinder.STRONGHOLD);
            }
        }));

        entries.add(new SimpleMenuAction(Constants.getString("jm.fullscreen.context.find_mineshaft"), new Runnable()
        {
            @Override
            public void run()
            {
                findStructure(StructureFinder.MINESHAFT);
            }
        }));

        contextMenu.open(mouseX, mouseY, width, height, entries);
    }

    /**
     * [zhenzi] Small adapter so the menu can be filled with plain labels + runnables.
     */
    private static class SimpleMenuAction implements ContextMenu.MenuAction
    {
        private final String label;
        private final Runnable runnable;

        private SimpleMenuAction(String label, Runnable runnable)
        {
            this.label = label;
            this.runnable = runnable;
        }

        @Override
        public String getLabel()
        {
            return label;
        }

        @Override
        public void run()
        {
            runnable.run();
        }
    }

    private void teleportPlayer(int blockX, int blockY, int blockZ)
    {
        if (mc.thePlayer == null)
        {
            return;
        }
        // [zhenzi] teleport through the vanilla command so this also works on a server
        mc.thePlayer.sendChatMessage("/tp " + mc.thePlayer.getCommandSenderName() + " "
                + blockX + " " + blockY + " " + blockZ);
        mc.displayGuiScreen(null);
    }

    /**
     * [zhenzi] Resolves the seed (single player directly, otherwise through an OP /seed) and then
     * runs the structure search. Villages and temples are deliberately not offered: their
     * placement depends on the biome provider, which the client can not evaluate.
     */
    private void findStructure(final int kind)
    {
        if (mc.thePlayer == null)
        {
            return;
        }
        if (mc.thePlayer.dimension != 0)
        {
            chatMessage(Constants.getString("jm.fullscreen.search.overworld_only"));
            return;
        }

        final Long seed = SeedStore.knownSeed(mc);
        if (seed != null)
        {
            runStructureSearch(seed, kind);
            return;
        }

        chatMessage(Constants.getString("jm.fullscreen.search.requesting_seed"));
        SeedStore.requestSeed(mc, new Runnable()
        {
            @Override
            public void run()
            {
                Long resolved = SeedStore.knownSeed(mc);
                if (resolved == null)
                {
                    chatMessage(Constants.getString("jm.fullscreen.search.no_seed"));
                    return;
                }
                runStructureSearch(resolved, kind);
            }
        }, new Runnable()
        {
            @Override
            public void run()
            {
                chatMessage(Constants.getString("jm.fullscreen.search.no_seed"));
            }
        });
    }

    private void runStructureSearch(long seed, int kind)
    {
        int fromX = MathHelper.floor_double(mc.thePlayer.posX);
        int fromZ = MathHelper.floor_double(mc.thePlayer.posZ);

        if (kind == StructureFinder.STRONGHOLD)
        {
            List<int[]> candidates = StructureFinder.sortByDistance(StructureFinder.strongholds(seed), fromX, fromZ);
            int[] best = candidates.get(0);
            reportStructure("jm.fullscreen.search.stronghold", best[0], best[1]);
            return;
        }

        int[] mineshaft = StructureFinder.nearestMineshaft(seed, fromX, fromZ, 200);
        if (mineshaft == null)
        {
            chatMessage(Constants.getString("jm.fullscreen.search.not_found",
                    Constants.getString("jm.fullscreen.search.mineshaft"), 3200));
            return;
        }

        reportStructure("jm.fullscreen.search.mineshaft", mineshaft[0], mineshaft[1]);
    }

    private void reportStructure(String nameKey, int blockX, int blockZ)
    {
        String name = Constants.getString(nameKey);
        int distance = StructureFinder.distance(new int[]{ blockX, blockZ },
                MathHelper.floor_double(mc.thePlayer.posX), MathHelper.floor_double(mc.thePlayer.posZ));

        Waypoint waypoint = Waypoint.at(blockX, safeSurfaceY(blockX, blockZ), blockZ,
                Waypoint.Type.Normal, mc.thePlayer.dimension);
        waypoint.setName(name + " (" + distance + "m)");
        waypoint.setColor(0xFF4444);
        WaypointStore.instance().save(waypoint);

        chatMessage(Constants.getString("jm.fullscreen.search.result", name, blockX, blockZ, distance));
    }

    /**
     * [zhenzi] Surface Y without generating chunks: unknown columns fall back to sea level.
     */
    private int safeSurfaceY(int blockX, int blockZ)
    {
        try
        {
            if (mc.theWorld != null && mc.theWorld.getChunkProvider().chunkExists(blockX >> 4, blockZ >> 4))
            {
                return getSurfaceY(blockX, blockZ);
            }
        }
        catch (Throwable t)
        {
            logger.warn("Unable to resolve surface height at {},{}: {}", blockX, blockZ, LogFormatter.toString(t));
        }
        return 64;
    }

    private void chatMessage(String text)
    {
        if (mc.thePlayer != null)
        {
            mc.thePlayer.addChatMessage(new ChatComponentText(text));
        }
    }

    /**
     * [zhenzi] Surface height for the clicked column, same rule the old double-click waypoint used.
     */
    private int getSurfaceY(int blockX, int blockZ)
    {
        try
        {
            Chunk chunk = mc.theWorld.getChunkFromChunkCoords(blockX >> 4, blockZ >> 4);
            if (chunk != null && !chunk.isEmpty())
            {
                return Math.max(1, chunk.getPrecipitationHeight(blockX & 15, blockZ & 15));
            }
        }
        catch (Throwable t)
        {
            logger.warn("Unable to resolve surface height at {},{}: {}", blockX, blockZ, LogFormatter.toString(t));
        }
        return 64;
    }

    @Override
    protected void mouseMovedOrUp(int mouseX, int mouseY, int which)
    {
        super.mouseMovedOrUp(mouseX, mouseY, which);

        if (isMouseOverButton(mouseX, mouseY))
        {
            return;
        }

        int blockSize = (int) Math.pow(2, fullMapProperties.zoomLevel.get());

        if (Mouse.isButtonDown(0) && !isScrolling)
        {
            isScrolling = true;
            msx = mx;
            msy = my;
        }
        else
        {
            if (!Mouse.isButtonDown(0) && isScrolling)
            {
                isScrolling = false;
                int mouseDragX = (mx - msx) * Math.max(1, scaleFactor) / blockSize;
                int mouseDragY = (my - msy) * Math.max(1, scaleFactor) / blockSize;
                msx = mx;
                msy = my;

                try
                {
                    gridRenderer.move(-mouseDragX, -mouseDragY);
                    gridRenderer.updateTiles(state.getCurrentMapType(), state.getZoom(), state.isHighQuality(), mc.displayWidth, mc.displayHeight, false, 0, 0);
                    gridRenderer.setZoom(fullMapProperties.zoomLevel.get());
                }
                catch (Exception e)
                {
                    logger.error("Error moving grid: {}", String.valueOf(e));
                }

                setFollow(false);
                refreshState();
            }
        }

        if (!isScrolling && which == -1)
        {
            BlockCoordIntPair blockCoord = gridRenderer.getBlockUnderMouse(Mouse.getEventX(), Mouse.getEventY(), mc.displayWidth, mc.displayHeight);
            layerDelegate.onMouseMove(mc, Mouse.getEventX(), Mouse.getEventY(), gridRenderer.getWidth(), gridRenderer.getHeight(), blockCoord);
        }
    }

    void zoomIn()
    {
        if (fullMapProperties.zoomLevel.get() < state.maxZoom)
        {
            setZoom(fullMapProperties.zoomLevel.get() + 1);
        }
    }

    void zoomOut()
    {
        if (fullMapProperties.zoomLevel.get() > state.minZoom)
        {
            setZoom(fullMapProperties.zoomLevel.get() - 1);
        }
    }

    private void setZoom(int zoom)
    {
        if (state.setZoom(zoom))
        {
            buttonZoomOut.setEnabled(fullMapProperties.zoomLevel.get() > state.minZoom);
            buttonZoomIn.setEnabled(fullMapProperties.zoomLevel.get() < state.maxZoom);
            refreshState();
        }
    }

    void toggleFollow()
    {
        setFollow(!state.follow.get());
    }

    void setFollow(Boolean follow)
    {
        state.follow.set(follow);
        if (state.follow.get())
        {
            refreshState();
        }
    }

    @Override
    public void keyTyped(char c, int i)
    {
        if (chat != null && !chat.isHidden())
        {
            chat.keyTyped(c, i);
            return;
        }

        if (contextMenu != null && contextMenu.keyTyped(c, i))
        {
            return;
        }

        if (i == Keyboard.KEY_O)
        {
            UIManager.getInstance().openOptionsManager();
            return;
        }

        if (i == Keyboard.KEY_ESCAPE || Constants.isPressed(Constants.KB_MAP))
        {
            UIManager.getInstance().closeAll();
            return;
        }
        boolean controlDown = Keyboard.isKeyDown(29) || Keyboard.isKeyDown(157);

        if (Constants.isPressed(Constants.KB_MAP_ZOOMIN))
        {
            if (controlDown)
            {
                Tile.switchTileRenderType();
            }
            else
            {
                zoomIn();
            }
            return;
        }

        if (Constants.isPressed(Constants.KB_MAP_ZOOMOUT))
        {
            if (controlDown)
            {
                Tile.switchTileDisplayQuality();
            }
            else
            {
                zoomOut();
            }
            return;
        }

        if (Constants.isPressed(Constants.KB_MAP_SWITCH_TYPE))
        {
            state.toggleMapType();
            KeyBinding.unPressAllKeys();
            return;
        }

        if (Constants.isPressed(Constants.KB_WAYPOINT))
        {
            Waypoint waypoint = Waypoint.of(mc.thePlayer);
            UIManager.getInstance().openWaypointEditor(waypoint, true, null);
            return;
        }

        // North
        if (Constants.isPressed(mc.gameSettings.keyBindForward))
        {
            moveCanvas(0, -16);
            return;
        }

        // West
        if (Constants.isPressed(mc.gameSettings.keyBindLeft))
        {
            moveCanvas(-16, 0);
            return;
        }

        // South
        if (Constants.isPressed(mc.gameSettings.keyBindBack))
        {
            moveCanvas(0, 16);
            return;
        }

        // East
        if (Constants.isPressed(mc.gameSettings.keyBindRight))
        {
            moveCanvas(16, 0);
            return;
        }

        // Open inventory
        if (Constants.isPressed(mc.gameSettings.keyBindInventory))
        {
            UIManager.getInstance().openInventory();
            return;
        }

        // Open chat
        if (Constants.isPressed(mc.gameSettings.keyBindChat))
        {
            openChat("");
            return;
        }

        // Open chat with command prefix (Minecraft.java does this in runTick() )
        if (Constants.isPressed(mc.gameSettings.keyBindCommand))
        {
            openChat("/");
            return;
        }

    }

    @Override
    public void updateScreen()
    {
        super.updateScreen();
        if (chat != null)
        {
            chat.updateScreen();
        }
        //layoutButtons();
    }

    @Override
    public void drawBackground(int layer)
    {
        DrawUtil.drawRectangle(0, 0, width, height, bgColor, 255);
    }

    void drawMap()
    {
        final boolean refreshReady = isRefreshReady();
        final StatTimer timer = refreshReady ? drawMapTimerWithRefresh : drawMapTimer;
        timer.start();

        try
        {
            sizeDisplay(false);

            int xOffset = 0;
            int yOffset = 0;

            if (isScrolling)
            {
                int blockSize = (int) Math.pow(2, fullMapProperties.zoomLevel.get());

                int mouseDragX = (mx - msx) * Math.max(1, scaleFactor) / blockSize;
                int mouseDragY = (my - msy) * Math.max(1, scaleFactor) / blockSize;

                xOffset = (mouseDragX * blockSize);
                yOffset = (mouseDragY * blockSize);

            }
            else
            {
                if (refreshReady)
                {
                    refreshState();
                }
                else
                {
                    gridRenderer.setContext(state.getWorldDir(), state.getCurrentMapType());
                }
            }

            // Clear GL error queue of anything that happened before JM starts drawing, don't report them
            gridRenderer.clearGlErrors(false);

            gridRenderer.updateRotation(0);
            float drawScale = fullMapProperties.textureSmall.get() ? 1f : 2f;

            if (state.follow.get())
            {
                gridRenderer.center(state.getCurrentMapType(), mc.thePlayer.posX, mc.thePlayer.posZ, fullMapProperties.zoomLevel.get());
            }
            gridRenderer.updateTiles(state.getCurrentMapType(), state.getZoom(), state.isHighQuality(), mc.displayWidth, mc.displayHeight, false, 0, 0);
            gridRenderer.draw(1f, xOffset, yOffset, fullMapProperties.showGrid.get());
            gridRenderer.draw(state.getDrawSteps(), xOffset, yOffset, drawScale, getMapFontScale(), 0);
            gridRenderer.draw(state.getDrawWaypointSteps(), xOffset, yOffset, drawScale, getMapFontScale(), 0);

            if (fullMapProperties.showSelf.get())
            {
                Point2D playerPixel = gridRenderer.getPixel(mc.thePlayer.posX, mc.thePlayer.posZ);
                if (playerPixel != null)
                {
                    DrawUtil.drawEntity(playerPixel.getX() + xOffset, playerPixel.getY() + yOffset, mc.thePlayer.rotationYawHead, false, TextureCache.instance().getPlayerLocatorSmall(), drawScale, 0);
                }
            }

            gridRenderer.draw(layerDelegate.getDrawSteps(), xOffset, yOffset, drawScale, getMapFontScale(), 0);

            DrawUtil.drawLabel(state.playerLastPos, mc.displayWidth / 2, mc.displayHeight, DrawUtil.HAlign.Center, DrawUtil.VAlign.Above,
                    statusBackgroundColor, statusBackgroundAlpha, statusForegroundColor, statusForegroundAlpha, getMapFontScale(), true);

            drawLogo();
        }
        finally
        {
            // Return resolution to normal scaling, even if drawing failed
            sizeDisplay(true);

            timer.stop();

            // Clear GL error queue of anything that happened during JM drawing and report them
            gridRenderer.clearGlErrors(true);
        }


        //GridRenderer.addDebugMessage(timer.getName(), timer.getSimpleReportString());
        //GridRenderer.addDebugMessage(StatTimer.get("GridRenderer.center").getName(), StatTimer.get("GridRenderer.center").getSimpleReportString());

    }

    private int getMapFontScale()
    {
        return (fullMapProperties.fontScale.get());
    }

    public void centerOn(Waypoint waypoint)
    {
        if (waypoint.getDimensions().contains(mc.thePlayer.dimension))
        {
            state.follow.set(false);
            state.requireRefresh();
            int x = waypoint.getX();
            int z = waypoint.getZ();

            gridRenderer.center(state.getCurrentMapType(), x, z, fullMapProperties.zoomLevel.get());
            refreshState();
            updateScreen();
        }
    }

    /**
     * Get a snapshot of the player's biome, effective map state, etc.
     */
    void refreshState()
    {
        // Check player status
        EntityPlayer player = mc.thePlayer;
        if (player == null)
        {
            logger.warn("Could not get player");
            return;
        }

        StatTimer timer = StatTimer.get("Fullscreen.refreshState");
        timer.start();

        // Update the state first
        fullMapProperties = JourneymapClient.getFullMapProperties();
        state.refresh(mc, player, fullMapProperties);

        if (state.getCurrentMapType().dimension != mc.thePlayer.dimension)
        {
            setFollow(true);
        }

        gridRenderer.setContext(state.getWorldDir(), state.getCurrentMapType());

        // Center core renderer
        if (state.follow.get())
        {
            gridRenderer.center(state.getCurrentMapType(), mc.thePlayer.posX, mc.thePlayer.posZ, fullMapProperties.zoomLevel.get());
        }
        else
        {
            gridRenderer.setZoom(fullMapProperties.zoomLevel.get());
        }

        // Update tiles
        gridRenderer.updateTiles(state.getCurrentMapType(), state.getZoom(), state.isHighQuality(), mc.displayWidth, mc.displayHeight, true, 0, 0);

        // Build list of drawSteps
        state.generateDrawSteps(mc, gridRenderer, waypointRenderer, radarRenderer, fullMapProperties, 1f, false);

        // Update player pos
        LocationFormat.LocationFormatKeys locationFormatKeys = locationFormat.getFormatKeys(fullMapProperties.locationFormat.get());
        state.playerLastPos = locationFormatKeys.format(fullMapProperties.locationFormatVerbose.get(),
                MathHelper.floor_double(mc.thePlayer.posX),
                MathHelper.floor_double(mc.thePlayer.posZ),
                MathHelper.floor_double(ForgeHelper.INSTANCE.getEntityBoundingBox(mc.thePlayer).minY),
                mc.thePlayer.chunkCoordY) + " " + state.getPlayerBiome();

        // Reset timer
        state.updateLastRefresh();
        timer.stop();
    }

    void openChat(String defaultText)
    {
        if (chat != null)
        {
            chat.setText(defaultText);
            chat.setHidden(false);
        }
        else
        {
            chat = new MapChat(defaultText, false);
            chat.setWorldAndResolution(mc, width, height);
        }
    }

    @Override
    public void close()
    {
        if (chat != null)
        {
            chat.close();
        }
    }

    // @Override
    public void onGuiClosed()
    {
        Keyboard.enableRepeatEvents(false);
    }

    boolean isRefreshReady()
    {
        if (isScrolling)
        {
            return false;
        }
        else
        {
            return state.shouldRefresh(super.mc, fullMapProperties) || gridRenderer.hasUnloadedTile();
        }
    }

    void moveCanvas(int deltaBlockX, int deltaBlockz)
    {
        refreshState();
        gridRenderer.move(deltaBlockX, deltaBlockz);
        gridRenderer.updateTiles(state.getCurrentMapType(), state.getZoom(), state.isHighQuality(), mc.displayWidth, mc.displayHeight, true, 0, 0);
        setFollow(false);
    }

    @Override
    protected void drawLogo()
    {
        if (logo.isDefunct())
        {
            logo = TextureCache.instance().getLogo();
        }
        DrawUtil.sizeDisplay(mc.displayWidth, mc.displayHeight);
        DrawUtil.drawImage(logo, 8, 8, false, 1, 0);
        DrawUtil.sizeDisplay(width, height);
    }

    @Override
    public final boolean doesGuiPauseGame()
    {
        return false;
    }

    /**
     * Set theme by name
     */
    public void setTheme(String name)
    {
        try
        {
            MiniMapProperties mmp = JourneymapClient.getMiniMapProperties(JourneymapClient.getActiveMinimapId());
            mmp.shape.set(Shape.Rectangle);
            mmp.showBiome.set(false);
            mmp.showTime.set(false);
            mmp.sizePercent.set(20);
            mmp.save();
            Theme theme = ThemeFileHandler.getThemeByName(name);
            ThemeFileHandler.setCurrentTheme(theme);
            UIManager.getInstance().getMiniMap().reset();
            ChatLog.announceI18N("jm.common.ui_theme_applied");
            UIManager.getInstance().closeAll();
        }
        catch (Exception e)
        {
            Journeymap.getLogger().error("Could not load Theme: {}", LogFormatter.toString(e));
        }
    }
}
