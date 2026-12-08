package dev.opticumeclient.client.modules.movement;

import dev.opticumeclient.client.modules.Category;
import dev.opticumeclient.client.modules.Module;
import dev.opticumeclient.client.setting.BooleanSetting;
import net.minecraft.world.entity.player.Input;

/**
 * SOCD (Simultaneous Opposing Cardinal Directions) Null-Movement resolver:
 * pressing A then D immediately prioritizes D without zeroing sideways impulse (and back to A if D is released).
 */
public class SnapTapModule extends Module {
    private static SnapTapModule INSTANCE;

    private final BooleanSetting strafeKeys = new BooleanSetting("Strafe (A / D)", "Приоритет последнего нажатия для A и D", true);
    private final BooleanSetting forwardKeys = new BooleanSetting("Forward (W / S)", "Приоритет последнего нажатия для W и S", false);

    private long leftPressNanos = 0L;
    private long rightPressNanos = 0L;
    private long forwardPressNanos = 0L;
    private long backwardPressNanos = 0L;

    public SnapTapModule() {
        super("SnapTap", "Мгновенная смена направления A/D и W/S по последнему нажатию (SOCD)", Category.MOVEMENT);
        INSTANCE = this;
        addSetting(strafeKeys);
        addSetting(forwardKeys);
    }

    public static SnapTapModule getInstance() {
        return INSTANCE;
    }

    public void recordKeyState(int keyCode, int action) {
        if (mc == null || mc.options == null || action != 1) return;
        long now = System.nanoTime();
        if (mc.options.keyLeft.matches(new net.minecraft.client.input.KeyEvent(keyCode, 0, 0))) {
            leftPressNanos = now;
        }
        if (mc.options.keyRight.matches(new net.minecraft.client.input.KeyEvent(keyCode, 0, 0))) {
            rightPressNanos = now;
        }
        if (mc.options.keyUp.matches(new net.minecraft.client.input.KeyEvent(keyCode, 0, 0))) {
            forwardPressNanos = now;
        }
        if (mc.options.keyDown.matches(new net.minecraft.client.input.KeyEvent(keyCode, 0, 0))) {
            backwardPressNanos = now;
        }
    }

    public Input resolveInput(Input raw) {
        if (!isEnabled() || raw == null) {
            return raw;
        }
        boolean fwd = raw.forward();
        boolean back = raw.backward();
        boolean left = raw.left();
        boolean right = raw.right();

        if (strafeKeys.isEnabled() && left && right) {
            if (leftPressNanos >= rightPressNanos) {
                right = false;
            } else {
                left = false;
            }
        }
        if (forwardKeys.isEnabled() && fwd && back) {
            if (forwardPressNanos >= backwardPressNanos) {
                back = false;
            } else {
                fwd = false;
            }
        }

        if (fwd == raw.forward() && back == raw.backward() && left == raw.left() && right == raw.right()) {
            return raw;
        }
        return new Input(fwd, back, left, right, raw.jump(), raw.shift(), raw.sprint());
    }
}
