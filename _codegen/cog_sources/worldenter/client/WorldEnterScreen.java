package com.kishku7.chunksmith.worldenter.client;

import com.kishku7.chunksmith.worldenter.WorldEnterPregen;
//[[[cog
// import cog, compat
// if compat.screen_extract(mcver):
//     cog.outl("import net.minecraft.client.gui.GuiGraphicsExtractor;")
// else:
//     cog.outl("import net.minecraft.client.gui.GuiGraphics;")
//]]]
import net.minecraft.client.gui.GuiGraphicsExtractor;
//[[[end]]]
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The world-enter screen: first a countdown to the pregen, then a filling bar and a live ETA, with
 * buttons that hand the world back to the player.
 *
 * <p>This is the first {@link Screen} in Chunksmith, so two vanilla behaviours are worth spelling out
 * rather than leaving as bare overrides -- both of them break the feature silently if omitted:
 *
 * <ul>
 *   <li><b>{@link #isPauseScreen()} must be false.</b> It defaults to TRUE, and a true pause screen
 *       halts the integrated server. That would stop the very generation this screen exists to
 *       display: the bar would sit at 0% forever, looking for all the world like the pregen never
 *       started. There is no error to read in that state, which is what makes it dangerous.
 *   <li><b>Every exit releases the world.</b> Closing the screen while the world is still frozen
 *       would leave the player standing in a world that does not tick, with no UI left to fix it
 *       and nothing on screen explaining why. So Escape is allowed -- but {@link #onClose()} always
 *       releases: during the countdown it cancels, and during the run it does what "Enter World Now"
 *       does.
 * </ul>
 *
 * <p>"Enter World Now" does NOT stop generation, and the screen says so. The remaining work carries on
 * in the background and yields to the player from then on, because release() hands the throttle's
 * player-reserve back at the same time. "Cancel Pregen" is the one that stops it.
 *
 * <p><b>Version drift.</b> 26.1 replaced the Screen render entry point and renamed the centred-text
 * call with it. Those two seams are generated; everything else here -- fill, Button.builder,
 * isPauseScreen, the protected {@code font} field -- is identical on every version this feature
 * supports (1.20.3 upward), read off the decompiled sources rather than assumed. That is why the
 * body below is shared rather than duplicated per era.
 */
public final class WorldEnterScreen extends Screen {

    private static final int BAR_WIDTH = 300;
    private static final int BAR_HEIGHT = 14;

    private static final int COLOR_TEXT = 0xFFFFFFFF;
    private static final int COLOR_DIM = 0xFFA0A0A0;
    private static final int COLOR_BAR_BORDER = 0xFF000000;
    private static final int COLOR_BAR_TRACK = 0xFF303030;
    private static final int COLOR_BAR_FILL = 0xFF3CB043;
    // Opaque, not translucent. The world behind this screen is the thing the player must not be
    // able to read anything into -- see the backdrop comment in the render method.
    private static final int COLOR_BACKDROP = 0xFF101010;

    /** Which set of buttons is up, so they are rebuilt when the countdown ends. */
    private boolean countingDown;

    public WorldEnterScreen() {
        super(Component.literal("Preparing your world"));
    }

    @Override
    protected void init() {
        countingDown = WorldEnterPregen.isCountingDown();
        int left = this.width / 2 - 154;
        int right = this.width / 2 + 4;
        int y = barTop() + 58;
        if (countingDown) {
            addRenderableWidget(Button.builder(Component.literal("Start Now"),
                    button -> WorldEnterPregen.startNow()).bounds(left, y, 150, 20).build());
        } else {
            addRenderableWidget(Button.builder(Component.literal("Enter World Now"),
                    button -> onClose()).bounds(left, y, 150, 20).build());
        }
        addRenderableWidget(Button.builder(Component.literal("Cancel Pregen"),
                button -> cancel()).bounds(right, y, 150, 20).build());
    }

    @Override
    public void tick() {
        super.tick();
        WorldEnterPregen.tickCountdown();
        if (countingDown != WorldEnterPregen.isCountingDown()) {
            rebuildWidgets();
        }
    }

    private void cancel() {
        WorldEnterPregen.cancel();
        super.onClose();
    }

    /**
     * False, deliberately -- see the class javadoc. A pause screen would stop the integrated server
     * and therefore stop the generation being displayed.
     */
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (WorldEnterPregen.isCountingDown()) {
            WorldEnterPregen.cancel();
        } else {
            WorldEnterPregen.release();
        }
        super.onClose();
    }

    @Override
    //[[[cog
    // import cog, compat
    // if compat.screen_extract_graphics_only(mcver):
    //     cog.outl("    public void extractRenderState(GuiGraphicsExtractor graphics) {")
    // elif compat.screen_extract(mcver):
    //     cog.outl("    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {")
    // else:
    //     cog.outl("    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {")
    //]]]
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
    //[[[end]]]
        int centerX = this.width / 2;
        int top = barTop();
        double fraction = WorldEnterPregen.fraction();

        // A FULL-SCREEN opaque backdrop, and the full-screen part is the point rather than the
        // styling. isPauseScreen() is false, so the live world renders behind this screen at full
        // brightness; this used to be a 400-wide panel in the middle of it, which left the world on
        // display around the edges for the whole run.
        //
        // That is not only a legibility problem. Minecraft's tick freeze exempts players
        // (TickRateManager.isEntityFrozen returns false for a Player), so before 3.17.2 the player
        // was the one thing still moving out there, and a reporter watched himself fall and
        // concluded the freeze had never engaged -- a correct freeze read as a broken one, from a
        // gap around the edge of a panel. The player is frozen too now, but the backdrop stays:
        // there is no version of this screen where showing a world the player cannot act in helps
        // them, and any future thing that does move behind it would tell the same lie.
        graphics.fill(0, 0, this.width, this.height, COLOR_BACKDROP);

        // ORDER MATTERS, and it is the reason this call is here rather than at the top of the
        // method. super draws the child widgets, so with super first the opaque backdrop above
        // paints straight OVER the button: it stayed clickable and answered `describe`, so the
        // functional gate passed green while the player could see no button at all. Backdrop, then
        // widgets, then our own text on top.
        //[[[cog
        // import cog, compat
        // if compat.screen_extract_graphics_only(mcver):
        //     cog.outl("        super.extractRenderState(graphics);")
        // elif compat.screen_extract(mcver):
        //     cog.outl("        super.extractRenderState(graphics, mouseX, mouseY, partial);")
        // else:
        //     cog.outl("        super.render(graphics, mouseX, mouseY, partial);")
        //]]]
        super.extractRenderState(graphics, mouseX, mouseY, partial);
        //[[[end]]]

        centered(graphics, this.title, centerX, top - 46, COLOR_TEXT);
        if (countingDown) {
            int seconds = WorldEnterPregen.countdownSeconds();
            centered(graphics,
                    Component.literal("Pregen starting in: " + seconds + (seconds == 1 ? " second" : " seconds")),
                    centerX, top, COLOR_TEXT);
            centered(graphics,
                    Component.literal("Cancel skips it for now. It is offered again the next time you load this world."),
                    centerX, top + 84, COLOR_DIM);
            return;
        }
        centered(graphics,
                Component.literal(WorldEnterPregen.headline()),
                centerX, top - 32, COLOR_DIM);

        int left = centerX - BAR_WIDTH / 2;
        int right = left + BAR_WIDTH;
        graphics.fill(left - 1, top - 1, right + 1, top + BAR_HEIGHT + 1, COLOR_BAR_BORDER);
        graphics.fill(left, top, right, top + BAR_HEIGHT, COLOR_BAR_TRACK);
        int filled = (int) Math.round(BAR_WIDTH * fraction);
        if (filled > 0) {
            graphics.fill(left, top, left + filled, top + BAR_HEIGHT, COLOR_BAR_FILL);
        }

        centered(graphics,
                Component.literal(String.format("%.1f%%  --  %,d chunks", fraction * 100.0,
                        WorldEnterPregen.chunksDone())),
                centerX, top + BAR_HEIGHT + 8, COLOR_TEXT);
        centered(graphics,
                Component.literal(WorldEnterPregen.eta()),
                centerX, top + BAR_HEIGHT + 22, COLOR_DIM);
        centered(graphics,
                Component.literal("Entering now will not stop it -- generation continues in the background."),
                centerX, top + 84, COLOR_DIM);
    }

    /**
     * Draws one centred line. It exists so the five call sites above need no per-era handling of
     * their own: the method name changed at 26.1 ({@code drawCenteredString} -> {@code centeredText})
     * and the graphics parameter type changed with it, and both are absorbed here.
     */
    //[[[cog
    // import cog, compat
    // if compat.screen_extract(mcver):
    //     cog.outl("    private void centered(GuiGraphicsExtractor g, Component text, int x, int y, int color) {")
    //     cog.outl("        g.centeredText(this.font, text, x, y, color);")
    // else:
    //     cog.outl("    private void centered(GuiGraphics g, Component text, int x, int y, int color) {")
    //     cog.outl("        g.drawCenteredString(this.font, text, x, y, color);")
    //]]]
    private void centered(GuiGraphicsExtractor g, Component text, int x, int y, int color) {
        g.centeredText(this.font, text, x, y, color);
    //[[[end]]]
    }

    private int barTop() {
        return this.height / 2 - BAR_HEIGHT / 2;
    }
}
