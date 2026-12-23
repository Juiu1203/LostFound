package com.example.lostfound;

import android.app.Application;

import androidx.appcompat.app.AppCompatDelegate;

import com.example.lostfound.db.DbHelper;
import com.example.lostfound.util.Constants;
import com.example.lostfound.util.SpUtils;

/**
 * 应用入口：启动时读取 SpUtils 中保存的主题模式并统一应用，
 * 保证杀进程重启后浅色/深色/跟随系统设置仍然生效。
 */
public class LostFoundApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        applySavedTheme();
        // 启动时触发数据库初始化：onOpen 会复制 assets 种子照片并按需回填 photo_path
        try {
            DbHelper.getInstance(this).getWritableDatabase();
        } catch (Exception e) {
            // 初始化异常不阻断应用启动，后续页面访问数据库时会再次尝试
        }
    }

    /** 读取 Constants.SP_THEME_MODE 并应用夜间模式 */
    private void applySavedTheme() {
        String mode = new SpUtils(this).getThemeMode();
        AppCompatDelegate.setDefaultNightMode(toNightMode(mode));
    }

    /** 主题模式字符串 → AppCompat 夜间模式常量 */
    public static int toNightMode(String mode) {
        if (Constants.THEME_LIGHT.equals(mode)) {
            return AppCompatDelegate.MODE_NIGHT_NO;
        }
        if (Constants.THEME_DARK.equals(mode)) {
            return AppCompatDelegate.MODE_NIGHT_YES;
        }
        return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
    }
}
