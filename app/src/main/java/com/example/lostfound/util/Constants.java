package com.example.lostfound.util;

/**
 * 全局常量：数据库、表名、Intent 参数、广播 action、SharedPreferences key、业务枚举。
 * 集中管理，避免各模块出现魔法字符串。
 */
public final class Constants {

    // ============ 数据库 ============
    public static final String DB_NAME = "lostfound.db";
    public static final int DB_VERSION = 4;

    // ============ 表名 ============
    public static final String TABLE_USER = "user";
    public static final String TABLE_ITEM = "item";

    // ============ Intent 参数 ============
    public static final String EXTRA_ITEM_ID = "extra_item_id";
    public static final String EXTRA_FILTER_TYPE = "extra_filter_type";
    public static final String EXTRA_PRESET_TYPE = "extra_preset_type";
    public static final String EXTRA_TYPE_LOCKED = "extra_type_locked";

    // ============ 广播 action ============
    public static final String ACTION_DATA_CHANGED = "com.example.lostfound.DATA_CHANGED";

    // ============ SharedPreferences ============
    public static final String SP_NAME = "lostfound_sp";
    public static final String SP_NICKNAME = "sp_nickname";
    public static final String SP_CONTACT = "sp_contact";
    public static final String SP_DEFAULT_TYPE = "sp_default_type";
    public static final String SP_THEME_MODE = "sp_theme_mode";
    public static final String SP_CURRENT_USER_ID = "sp_current_user_id";
    public static final String SP_RECENT_VIEWED = "sp_recent_viewed";
    public static final String SP_CHAT_HISTORY = "sp_chat_history";
    public static final String SP_AVATAR_PATH = "sp_avatar_path";
    // 登录会话
    public static final String SP_LOGGED_IN = "sp_logged_in";
    public static final String SP_LOGGED_IN_USER_ID = "sp_logged_in_user_id";
    public static final String SP_LOGGED_IN_ACCOUNT = "sp_logged_in_account";

    // ============ 类型 ============
    public static final String TYPE_LOST = "lost";    // 寻物
    public static final String TYPE_FOUND = "found";  // 招领

    // ============ 状态 ============
    public static final String STATUS_PENDING = "pending";    // 待认领
    public static final String STATUS_RESOLVED = "resolved";  // 已找回 / 已完成

    // ============ 主题模式 ============
    public static final String THEME_SYSTEM = "system"; // 跟随系统
    public static final String THEME_LIGHT = "light";   // 浅色
    public static final String THEME_DARK = "dark";     // 深色

    // ============ 类别 ============
    public static final String[] CATEGORIES = {"证件", "电子产品", "书籍", "生活用品", "其他"};

    // ============ 列表上限 ============
    public static final int MAX_RECENT_VIEWED = 10; // 最近浏览最多保留 10 条
    public static final int MAX_CHAT_HISTORY = 20;  // 聊天记录最多保留 20 条

    private Constants() {
        // 工具类禁止实例化
    }
}
