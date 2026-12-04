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

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        try {
            if (currentPackage == null || !currentPackage.contains("limelight")) return false;

            final int action = event.getAction();
            final int kc = event.getKeyCode();

            // ROM 可能把物理 ESC 映射成 BACK，统一转成 Windows 的 ESC(VK 0x1B)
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
