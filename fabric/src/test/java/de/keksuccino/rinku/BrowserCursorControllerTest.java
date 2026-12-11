package de.keksuccino.rinku;

import org.cef.misc.CefCursorType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BrowserCursorControllerTest {

    private final BrowserCursorController controller = new BrowserCursorController();
    private final RecordingBackend backend = new RecordingBackend();

    @Test
    void grabbedMinecraftMouseRejectsVisibleAndHiddenBrowserCursorChanges() {
        this.backend.mouseGrabbed = true;

        this.controller.apply(CefCursorType.HAND, this.backend);
        this.controller.apply(CefCursorType.NONE, this.backend);

        assertEquals(0, this.backend.hideCalls);
        assertEquals(0, this.backend.selectCalls);
        assertEquals(0, this.backend.showCalls);
        assertNull(this.backend.lastSelectedCursor);
    }

    @Test
    void grabbedMinecraftMouseWinsOverKeyboardNavigation() {
        this.backend.mouseGrabbed = true;
        this.backend.hiddenForKeyboardInput = true;

        this.controller.apply(CefCursorType.IBEAM, this.backend);

        assertEquals(0, this.backend.selectCalls);
        assertEquals(0, this.backend.showCalls);
    }

    @Test
    void ungrabbedMouseCanBeHiddenByTheBrowser() {
        this.controller.apply(CefCursorType.NONE, this.backend);

        assertEquals(1, this.backend.hideCalls);
        assertEquals(0, this.backend.selectCalls);
        assertEquals(0, this.backend.showCalls);
    }

    @Test
    void ungrabbedMouseReceivesTheRequestedVisibleCursor() {
        this.controller.apply(CefCursorType.IBEAM, this.backend);

        assertEquals(0, this.backend.hideCalls);
        assertEquals(1, this.backend.selectCalls);
        assertEquals(1, this.backend.showCalls);
        assertEquals(CefCursorType.IBEAM, this.backend.lastSelectedCursor);
    }

    @Test
    void keyboardNavigationKeepsTheCursorHiddenButUpdatesItsShape() {
        this.backend.hiddenForKeyboardInput = true;

        this.controller.apply(CefCursorType.HAND, this.backend);

        assertEquals(0, this.backend.hideCalls);
        assertEquals(1, this.backend.selectCalls);
        assertEquals(0, this.backend.showCalls);
        assertEquals(CefCursorType.HAND, this.backend.lastSelectedCursor);
    }

    @Test
    void browserCanStillHideTheCursorDuringKeyboardNavigation() {
        this.backend.hiddenForKeyboardInput = true;

        this.controller.apply(CefCursorType.NONE, this.backend);

        assertEquals(1, this.backend.hideCalls);
        assertEquals(0, this.backend.selectCalls);
        assertEquals(0, this.backend.showCalls);
    }

    @Test
    void cursorBecomesVisibleAgainOnceKeyboardNavigationEnded() {
        this.backend.hiddenForKeyboardInput = true;
        this.controller.apply(CefCursorType.HAND, this.backend);
        this.backend.hiddenForKeyboardInput = false;

        this.controller.apply(CefCursorType.IBEAM, this.backend);

        assertEquals(2, this.backend.selectCalls);
        assertEquals(1, this.backend.showCalls);
        assertEquals(CefCursorType.IBEAM, this.backend.lastSelectedCursor);
    }

    @Test
    void nullInputsFailBeforeAnyCursorMutation() {
        assertThrows(NullPointerException.class, () -> this.controller.apply(null, this.backend));
        assertThrows(NullPointerException.class, () -> this.controller.apply(CefCursorType.POINTER, null));

        assertEquals(0, this.backend.hideCalls);
        assertEquals(0, this.backend.selectCalls);
        assertEquals(0, this.backend.showCalls);
    }

    private static final class RecordingBackend implements BrowserCursorController.CursorBackend {

        private boolean mouseGrabbed;
        private boolean hiddenForKeyboardInput;
        private int hideCalls;
        private int selectCalls;
        private int showCalls;
        private CefCursorType lastSelectedCursor;

        @Override
        public boolean isMouseGrabbed() {
            return this.mouseGrabbed;
        }

        @Override
        public boolean isCursorHiddenForKeyboardInput() {
            return this.hiddenForKeyboardInput;
        }

        @Override
        public void hideCursor() {
            this.hideCalls++;
        }

        @Override
        public void selectCursor(CefCursorType cursorType) {
            this.selectCalls++;
            this.lastSelectedCursor = cursorType;
        }

        @Override
        public void showCursor() {
            this.showCalls++;
        }

    }

}
