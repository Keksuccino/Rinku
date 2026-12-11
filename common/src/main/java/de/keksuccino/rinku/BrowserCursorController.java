package de.keksuccino.rinku;

import org.cef.misc.CefCursorType;

import java.util.Objects;

/** Applies browser cursor changes without taking cursor ownership away from Minecraft gameplay or keyboard navigation. */
final class BrowserCursorController {

    void apply(CefCursorType cursorType, CursorBackend backend) {
        Objects.requireNonNull(cursorType);
        Objects.requireNonNull(backend);
        if (backend.isMouseGrabbed()) return;

        if (cursorType == CefCursorType.NONE) {
            backend.hideCursor();
            return;
        }
        backend.selectCursor(cursorType);
        // Minecraft hides the cursor while the user navigates with the keyboard and shows it again on the next mouse input.
        // Only the shape changes meanwhile, so the cursor doesn't come back while the user still uses the keyboard.
        if (!backend.isCursorHiddenForKeyboardInput()) {
            backend.showCursor();
        }
    }

    interface CursorBackend {

        boolean isMouseGrabbed();

        /** Whether Minecraft currently hides the cursor because the last input came from keyboard navigation. */
        boolean isCursorHiddenForKeyboardInput();

        void hideCursor();

        void selectCursor(CefCursorType cursorType);

        void showCursor();

    }

}
