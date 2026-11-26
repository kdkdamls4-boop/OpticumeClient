package dev.opticumeclient.client.gui;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Human-readable keybind label formatting utility.
 */
public final class KeyNameUtil {
    private KeyNameUtil() {
    }

    public static String getKeyName(int key) {
        if (key <= 0 || key == InputConstants.UNKNOWN.getValue()) return "NONE";
        return switch (key) {
            case InputConstants.KEY_RSHIFT -> "RSHIFT";
            case InputConstants.KEY_LSHIFT -> "LSHIFT";
            case InputConstants.KEY_RCONTROL -> "RCTRL";
            case InputConstants.KEY_LCONTROL -> "LCTRL";
            case InputConstants.KEY_RALT -> "RALT";
            case InputConstants.KEY_LALT -> "LALT";
            case InputConstants.KEY_SPACE -> "SPACE";
            case InputConstants.KEY_TAB -> "TAB";
            case InputConstants.KEY_CAPSLOCK -> "CAPS";
            case InputConstants.KEY_INSERT -> "INS";
            case InputConstants.KEY_HOME -> "HOME";
            case InputConstants.KEY_END -> "END";
            case InputConstants.KEY_PAGEUP -> "PGUP";
            case InputConstants.KEY_PAGEDOWN -> "PGDN";
            case InputConstants.KEY_UP -> "UP";
            case InputConstants.KEY_DOWN -> "DOWN";
            case InputConstants.KEY_LEFT -> "LEFT";
            case InputConstants.KEY_RIGHT -> "RIGHT";
            default -> {
                if (key >= InputConstants.KEY_F1 && key <= InputConstants.KEY_F12) {
                    yield "F" + (key - InputConstants.KEY_F1 + 1);
                }
                String glfwName;
                try {
                    glfwName = InputConstants.Type.KEYBOARD.getOrCreate(key).getDisplayName().getString();
                } catch (Throwable t) {
                    glfwName = null;
                }
                yield (glfwName != null && !glfwName.isBlank()) ? glfwName.toUpperCase() : "KEY_" + key;
            }
        };
    }
}
