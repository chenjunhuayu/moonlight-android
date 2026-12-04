package com.limelight;

import android.accessibilityservice.AccessibilityService;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.jni.MoonBridge;

public class PhysicalKeyboardAccessibilityService extends AccessibilityService {
    private KeyboardTranslator translator;
    private volatile String currentPackage = "";

    // vivo 键盘的 Fn 键码（非标准 KEYCODE_FUNCTION）
    private static final int KEYCODE_FN_VIVO = 521;
    private boolean fnDown = false;

    @Override public void onServiceConnected() {}

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event != null && event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence pkg = event.getPackageName();
            if (pkg != null) currentPackage = pkg.toString();
        }
    }

    @Override public void onInterrupt() {}

    private byte modifiersFromMetaState(int meta) {
        int m = 0;
        if ((meta & KeyEvent.META_SHIFT_ON) != 0) m |= KeyboardPacket.MODIFIER_SHIFT;
        if ((meta & KeyEvent.META_CTRL_ON) != 0)  m |= KeyboardPacket.MODIFIER_CTRL;
        if ((meta & KeyEvent.META_ALT_ON) != 0)   m |= KeyboardPacket.MODIFIER_ALT;
        if ((meta & KeyEvent.META_META_ON) != 0)  m |= KeyboardPacket.MODIFIER_META;
        return (byte) m;
    }

    private static boolean isFnComboKey(int kc) {
        return (kc >= KeyEvent.KEYCODE_1 && kc <= KeyEvent.KEYCODE_9)
                || kc == KeyEvent.KEYCODE_0
                || kc == KeyEvent.KEYCODE_MINUS
                || kc == KeyEvent.KEYCODE_EQUALS;
    }

    private static short fnComboToVk(int kc) {
        if (kc >= KeyEvent.KEYCODE_1 && kc <= KeyEvent.KEYCODE_9) {
            return (short) (0x70 + (kc - KeyEvent.KEYCODE_1));   // F1..F9
        }
        if (kc == KeyEvent.KEYCODE_0)       return (short) 0x79;  // F10
        if (kc == KeyEvent.KEYCODE_MINUS)   return (short) 0x7A;  // F11
        if (kc == KeyEvent.KEYCODE_EQUALS)  return (short) 0x7B;  // F12
        return 0;
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        try {
            if (currentPackage == null || !currentPackage.contains("limelight")) return false;

            final int action = event.getAction();
            final int kc = event.getKeyCode();

            // vivo 的 Fn 键：只记录状态，不发给远端
            if (kc == KEYCODE_FN_VIVO) {
                if (action == KeyEvent.ACTION_DOWN) fnDown = true;
                else if (action == KeyEvent.ACTION_UP) fnDown = false;
                return true;
            }

            // Fn + 数字/符号 → F1~F12
            if (fnDown && isFnComboKey(kc)) {
                if (action == KeyEvent.ACTION_DOWN) {
                    short fkey = fnComboToVk(kc);
                    if (fkey != 0) {
                        MoonBridge.sendKeyboardInput(fkey, KeyboardPacket.KEY_DOWN, (byte) 0, (byte) 0);
                        MoonBridge.sendKeyboardInput(fkey, KeyboardPacket.KEY_UP, (byte) 0, (byte) 0);
                    }
                }
                return true;   // DOWN/UP 都吃掉，避免远端收到孤立按键
            }

            // ROM 把 ESC 映射成 BACK，统一转成 Windows 的 ESC(VK 0x1B)
            if (kc == KeyEvent.KEYCODE_ESCAPE || kc == KeyEvent.KEYCODE_BACK) {
                if (action == KeyEvent.ACTION_DOWN || action == KeyEvent.ACTION_UP) {
                    byte escDir = (action == KeyEvent.ACTION_DOWN)
                            ? KeyboardPacket.KEY_DOWN : KeyboardPacket.KEY_UP;
                    MoonBridge.sendKeyboardInput((short) 0x1B, escDir, (byte) 0, (byte) 0);
                    return true;
                }
                return false;
            }

            if (action == KeyEvent.ACTION_MULTIPLE) {
                String chars = event.getCharacters();
                if (chars != null && !chars.isEmpty()) {
                    MoonBridge.sendUtf8Text(chars);
                    return true;
                }
                return false;
            }

            if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return false;

            if (translator == null) translator = new KeyboardTranslator();
            short vk = translator.translate(kc, event.getDeviceId());
            if (vk == 0) return false;

            byte dir = (action == KeyEvent.ACTION_DOWN) ? KeyboardPacket.KEY_DOWN : KeyboardPacket.KEY_UP;
            MoonBridge.sendKeyboardInput(vk, dir, modifiersFromMetaState(event.getMetaState()), (byte) 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
