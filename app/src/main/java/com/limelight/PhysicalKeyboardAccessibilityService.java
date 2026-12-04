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

    // ===== vivo 键盘按键码 =====
    private static final int KC_FN_VIVO       = 521;
    private static final int KC_SONAR         = 526;   // 框选截屏
    private static final int KC_SYSQR         = 120;   // 全屏截屏
    private static final int KC_SCREEN_REC    = 527;   // 录屏
    private static final int KC_MUTE          = 164;   // 静音
    private static final int KC_VOL_DOWN      = 25;
    private static final int KC_VOL_UP        = 24;
    private static final int KC_APP1          = 523;
    private static final int KC_APP2          = 524;
    private static final int KC_AGENT         = 543;   // AI 助手
    private static final int KC_GLOBAL_SEARCH = 528;   // 搜索

    // ===== Windows 虚拟键码 =====
    private static final int VK_LWIN     = 0x5B;
    private static final int VK_SHIFT    = 0x10;
    private static final int VK_ESCAPE   = 0x1B;
    private static final int VK_SNAPSHOT = 0x2C;
    private static final int VK_T        = 0x54;
    private static final int VK_R        = 0x52;
    private static final int VK_S        = 0x53;
    private static final int VK_VOL_MUTE = 0xAD;
    private static final int VK_VOL_DOWN = 0xAE;
    private static final int VK_VOL_UP   = 0xAF;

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

    // ===== 工具方法 =====
    private static void sendVk(int vk, boolean down) {
        MoonBridge.sendKeyboardInput((short) vk,
                down ? KeyboardPacket.KEY_DOWN : KeyboardPacket.KEY_UP, (byte) 0, (byte) 0);
    }

    private static void tap(int vk) {
        sendVk(vk, true);
        sendVk(vk, false);
    }

    private static void combo2(int mod, int key) {
        sendVk(mod, true);
        sendVk(key, true);
        sendVk(key, false);
        sendVk(mod, false);
    }

    private static void combo3(int mod1, int mod2, int key) {
        sendVk(mod1, true);
        sendVk(mod2, true);
        sendVk(key, true);
        sendVk(key, false);
        sendVk(mod2, false);
        sendVk(mod1, false);
    }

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
        if (kc >= KeyEvent.KEYCODE_1 && kc <= KeyEvent.KEYCODE_9)
            return (short) (0x70 + (kc - KeyEvent.KEYCODE_1));   // F1..F9
        if (kc == KeyEvent.KEYCODE_0)      return (short) 0x79;  // F10
        if (kc == KeyEvent.KEYCODE_MINUS)  return (short) 0x7A;  // F11
        if (kc == KeyEvent.KEYCODE_EQUALS) return (short) 0x7B;  // F12
        return 0;
    }

    private static boolean isTopRowKey(int kc) {
        return kc == KC_SONAR || kc == KC_SYSQR || kc == KC_SCREEN_REC
                || kc == KC_MUTE || kc == KC_VOL_DOWN || kc == KC_VOL_UP
                || kc == KC_APP1 || kc == KC_APP2 || kc == KC_AGENT
                || kc == KC_GLOBAL_SEARCH;
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        try {
            // 只在串流界面接管键盘，其余情况一律放行
            if (currentPackage == null || !currentPackage.contains("limelight")) return false;

            final int action = event.getAction();
            final int kc = event.getKeyCode();

            // ---------- 1. Fn 状态 ----------
            if (kc == KC_FN_VIVO) {
                if (action == KeyEvent.ACTION_DOWN) fnDown = true;
                else if (action == KeyEvent.ACTION_UP) fnDown = false;
                return true;
            }

            // ---------- 2. Fn + 数字/符号 → F1~F12 ----------
            if (fnDown && isFnComboKey(kc)) {
                if (action == KeyEvent.ACTION_DOWN) {
                    short fkey = fnComboToVk(kc);
                    if (fkey != 0) tap(fkey);
                }
                return true;
            }

            // ---------- 3. ESC / BACK → Windows ESC ----------
            if (kc == KeyEvent.KEYCODE_ESCAPE || kc == KeyEvent.KEYCODE_BACK) {
                if (action == KeyEvent.ACTION_DOWN || action == KeyEvent.ACTION_UP) {
                    sendVk(VK_ESCAPE, action == KeyEvent.ACTION_DOWN);
                    return true;
                }
                return false;
            }

            // ---------- 4. 顶排功能键 ----------
            if (isTopRowKey(kc)) {
                if (action == KeyEvent.ACTION_DOWN) {
                    switch (kc) {
                        case KC_SONAR:         combo3(VK_LWIN, VK_SHIFT, VK_T); return true; // 框选截屏
                        case KC_SYSQR:         tap(VK_SNAPSHOT);                return true; // 全屏截屏
                        case KC_SCREEN_REC:    combo3(VK_LWIN, VK_SHIFT, VK_R); return true; // 录屏
                        case KC_MUTE:          tap(VK_VOL_MUTE);                return true;
                        case KC_VOL_DOWN:      tap(VK_VOL_DOWN);                return true;
                        case KC_VOL_UP:        tap(VK_VOL_UP);                  return true;
                        case KC_GLOBAL_SEARCH: combo2(VK_LWIN, VK_S);           return true; // 搜索
                        case KC_APP1:          return true;   // 吃掉
                        case KC_APP2:          return true;   // 吃掉
                        case KC_AGENT:         return true;   // AI 助手，吃掉
                        default: break;
                    }
                }
                // UP 也吃掉，避免落到系统触发本地行为
                return action == KeyEvent.ACTION_UP;
            }

            // 亮度(220/221)、触摸板(335) 不在此表内 → 走下面默认逻辑，保留本地行为

            // ---------- 5. 输入法提交的文本 ----------
            if (action == KeyEvent.ACTION_MULTIPLE) {
                String chars = event.getCharacters();
                if (chars != null && !chars.isEmpty()) {
                    MoonBridge.sendUtf8Text(chars);
                    return true;
                }
                return false;
            }

            if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return false;

            // ---------- 6. 普通按键（带修饰键） ----------
            if (translator == null) translator = new KeyboardTranslator();
            short vk = translator.translate(kc, event.getDeviceId());
            if (vk == 0) return false;

            byte mod = modifiersFromMetaState(event.getMetaState());
            MoonBridge.sendKeyboardInput(vk,
                    action == KeyEvent.ACTION_DOWN ? KeyboardPacket.KEY_DOWN : KeyboardPacket.KEY_UP,
                    mod, (byte) 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
