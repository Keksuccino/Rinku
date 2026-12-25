package de.keksuccino.rinku;

import com.mojang.blaze3d.font.GlyphInfo;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.components.AbstractContainerWidget;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Builds the real options screen without starting the game.<br>
 * The {@link Minecraft} instance never runs its constructor. It only carries the few fields the screen reads while building its widgets.
 */
class OptionsScreenTest {

    @BeforeAll
    static void installMinecraft() throws ReflectiveOperationException {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Minecraft minecraft = (Minecraft) ((Unsafe) unsafeField.get(null)).allocateInstance(Minecraft.class);
        setField(Minecraft.class, minecraft, "font", new Font(new FixedWidthFontProvider()));
        setField(Minecraft.class, minecraft, "lastInputType", InputType.NONE);
        setField(Minecraft.class, null, "instance", minecraft);
        // Default settings that never got loaded from disk, so the test doesn't create a config file
        setField(Rinku.class, null, "settings", new RinkuSettings());
    }

    @AfterAll
    static void uninstallMinecraft() throws ReflectiveOperationException {
        setField(Minecraft.class, null, "instance", null);
        setField(Rinku.class, null, "settings", null);
    }

    @Test
    void everyTabShowsItsOptions() {
        TestOptionsScreen screen = new TestOptionsScreen(640, 360);

        assertEveryTabShowsItsOptions(screen);
    }

    @Test
    void everyTabShowsItsOptionsAfterRebuildingTheScreen() {
        TestOptionsScreen screen = new TestOptionsScreen(640, 360);

        screen.rebuildWidgets();

        assertEveryTabShowsItsOptions(screen);
    }

    @Test
    void everyTabShowsItsOptionsInTheSmallestWindow() {
        assertEveryTabShowsItsOptions(new TestOptionsScreen(320, 240));
    }

    private static void assertEveryTabShowsItsOptions(TestOptionsScreen screen) {
        TabNavigationBar tabs = findOnlyChild(screen, TabNavigationBar.class);
        for (int index = 0; index < tabs.getTabs().size(); index++) {
            tabs.selectTab(index, false);
            String tab = "tab " + index;
            AbstractContainerWidget container = findOnlyChild(screen, AbstractContainerWidget.class);
            List<AbstractWidget> options = container.children().stream().map(AbstractWidget.class::cast).toList();
            assertFalse(options.isEmpty(), tab + " has no options");
            assertTrue(container.getY() >= tabs.getRectangle().bottom() && container.getBottom() <= screen.height, tab + " is outside of the screen");
            assertEquals(container.getY(), options.getFirst().getY(), tab + " doesn't start with its first option");
            for (AbstractWidget option : options) {
                assertTrue(option.visible && option.getWidth() > 0 && option.getX() >= container.getX() && option.getRight() <= container.getRight(), tab + " cuts off an option");
            }
        }
    }

    private static <T extends GuiEventListener> T findOnlyChild(TestOptionsScreen screen, Class<T> type) {
        List<T> children = screen.children().stream().filter(type::isInstance).map(type::cast).toList();
        assertEquals(1, children.size(), type.getSimpleName() + " count");
        return children.getFirst();
    }

    private static void setField(Class<?> owner, Object target, String name, Object value) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    /** Makes the protected screen lifecycle callable and skips {@code Screen#init(int, int)}, which needs a running narrator. */
    private static final class TestOptionsScreen extends OptionsScreen {

        private TestOptionsScreen(int width, int height) {
            super(null);
            this.width = width;
            this.height = height;
            this.init();
        }

        @Override
        protected void rebuildWidgets() {
            super.rebuildWidgets();
        }

    }

    /** Lets the screen measure text without loading any fonts. */
    private static final class FixedWidthFontProvider implements Font.Provider, GlyphSource, BakedGlyph {

        @Override
        public GlyphSource glyphs(FontDescription font) {
            return this;
        }

        @Override
        public EffectGlyph effect() {
            throw new UnsupportedOperationException();
        }

        @Override
        public BakedGlyph getGlyph(int codepoint) {
            return this;
        }

        @Override
        public BakedGlyph getRandomGlyph(RandomSource random, int width) {
            return this;
        }

        @Override
        public GlyphInfo info() {
            return GlyphInfo.simple(6.0F);
        }

        @Override
        public TextRenderable.Styled createGlyph(float x, float y, int color, int shadowColor, Style style, float boldOffset, float shadowOffset) {
            throw new UnsupportedOperationException();
        }

    }

}
