package com.example.lostfound.util;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.lostfound.model.Item;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * SharedPreferences 封装：统一读写 昵称/联系方式/默认类型/主题/最近浏览/聊天记录。
 * 最近浏览最多 10 条（新的在前）；聊天记录最多 20 条。
 */
public class SpUtils {

    private final SharedPreferences sp;

    public SpUtils(Context context) {
        sp = context.getSharedPreferences(Constants.SP_NAME, Context.MODE_PRIVATE);
    }

    // ==================== 登录会话 ====================
    /** 写入登录会话：记录登录状态、用户 id 与账号，并同步旧版当前用户 id */
    public void setLoggedIn(long userId, String account) {
        sp.edit()
                .putBoolean(Constants.SP_LOGGED_IN, true)
                .putLong(Constants.SP_LOGGED_IN_USER_ID, userId)
                .putString(Constants.SP_LOGGED_IN_ACCOUNT, account == null ? "" : account)
                .putLong(Constants.SP_CURRENT_USER_ID, userId)
                .apply();
    }

    /** 清除登录会话（退出登录） */
    public void clearLoggedIn() {
        sp.edit()
                .remove(Constants.SP_LOGGED_IN)
                .remove(Constants.SP_LOGGED_IN_USER_ID)
                .remove(Constants.SP_LOGGED_IN_ACCOUNT)
                .remove(Constants.SP_CURRENT_USER_ID)
                // 清理旧版单值资料缓存，避免切换账号时串号
                .remove(Constants.SP_NICKNAME)
                .remove(Constants.SP_CONTACT)
                .remove(Constants.SP_DEFAULT_TYPE)
                .apply();
    }

    /** 是否已登录 */
    public boolean isLoggedIn() {
        return sp.getBoolean(Constants.SP_LOGGED_IN, false)
                && sp.getLong(Constants.SP_LOGGED_IN_USER_ID, -1L) > 0;
    }

    /** 当前登录用户 id；未登录返回 -1 */
    public long getLoggedInUserId() {
        return sp.getLong(Constants.SP_LOGGED_IN_USER_ID, -1L);
    }

    /** 当前登录账号；未登录返回空字符串 */
    public String getLoggedInAccount() {
        return sp.getString(Constants.SP_LOGGED_IN_ACCOUNT, "");
    }

    // ==================== 当前用户 ====================
    /**
     * 当前业务用户 id：登录后返回登录用户 id；
     * 未登录时回退旧版 SP_CURRENT_USER_ID（默认 1，业务页未登录不可达）。
     */
    public long getCurrentUserId() {
        if (isLoggedIn()) {
            long loggedId = sp.getLong(Constants.SP_LOGGED_IN_USER_ID, -1L);
            if (loggedId > 0) {
                return loggedId;
            }
        }
        return sp.getLong(Constants.SP_CURRENT_USER_ID, 1L);
    }

    public void setCurrentUserId(long userId) {
        sp.edit().putLong(Constants.SP_CURRENT_USER_ID, userId).apply();
    }

    /** 判断信息是否由当前登录用户发布 */
    public boolean isCurrentUserItem(Item item) {
        return item != null && item.getUserId() == getCurrentUserId();
    }

    /** 按当前用户隔离的资料 key（sp_nickname_<userId> 等） */
    private String userScopedKey(String baseKey) {
        return baseKey + "_" + getCurrentUserId();
    }

    // ==================== 昵称（按当前用户隔离） ====================
    public String getNickname() {
        String key = userScopedKey(Constants.SP_NICKNAME);
        if (sp.contains(key)) {
            return sp.getString(key, "");
        }
        if (getCurrentUserId() == 1L) {
            return sp.getString(Constants.SP_NICKNAME, "小黄同学");
        }
        return "";
    }

    public void setNickname(String nickname) {
        String value = nickname == null ? "" : nickname;
        sp.edit().putString(userScopedKey(Constants.SP_NICKNAME), value).apply();
        if (getCurrentUserId() == 1L) {
            // 兼容旧版 key（默认用户）
            sp.edit().putString(Constants.SP_NICKNAME, value).apply();
        }
    }

    // ==================== 联系方式（按当前用户隔离） ====================
    public String getContact() {
        String key = userScopedKey(Constants.SP_CONTACT);
        if (sp.contains(key)) {
            return sp.getString(key, "");
        }
        if (getCurrentUserId() == 1L) {
            return sp.getString(Constants.SP_CONTACT, "");
        }
        return "";
    }

    public void setContact(String contact) {
        String value = contact == null ? "" : contact;
        sp.edit().putString(userScopedKey(Constants.SP_CONTACT), value).apply();
        if (getCurrentUserId() == 1L) {
            sp.edit().putString(Constants.SP_CONTACT, value).apply();
        }
    }

    // ==================== 本地头像路径 ====================
    public String getAvatarPath() {
        return sp.getString(Constants.SP_AVATAR_PATH, "");
    }

    public void setAvatarPath(String path) {
        sp.edit().putString(Constants.SP_AVATAR_PATH, path == null ? "" : path).apply();
    }

    // ==================== 默认发布类型（按当前用户隔离） ====================
    public String getDefaultType() {
        String key = userScopedKey(Constants.SP_DEFAULT_TYPE);
        if (sp.contains(key)) {
            return sp.getString(key, Constants.TYPE_LOST);
        }
        if (getCurrentUserId() == 1L) {
            return sp.getString(Constants.SP_DEFAULT_TYPE, Constants.TYPE_LOST);
        }
        return Constants.TYPE_LOST;
    }

    public void setDefaultType(String type) {
        sp.edit().putString(userScopedKey(Constants.SP_DEFAULT_TYPE), type).apply();
        if (getCurrentUserId() == 1L) {
            sp.edit().putString(Constants.SP_DEFAULT_TYPE, type).apply();
        }
    }

    // ==================== 主题模式 ====================
    public String getThemeMode() {
        return sp.getString(Constants.SP_THEME_MODE, Constants.THEME_SYSTEM);
    }

    public void setThemeMode(String mode) {
        sp.edit().putString(Constants.SP_THEME_MODE, mode).apply();
    }

    // ==================== 最近浏览（最多 10 条，新的在前） ====================
    public List<Long> getRecentViewedIds() {
        List<Long> ids = new ArrayList<>();
        String json = sp.getString(Constants.SP_RECENT_VIEWED, "[]");
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                ids.add(array.getLong(i));
            }
        } catch (JSONException e) {
            // 解析失败按空列表处理
        }
        return ids;
    }

    public void addRecentViewed(long itemId) {
        List<Long> ids = getRecentViewedIds();
        ids.remove(Long.valueOf(itemId)); // 已存在则先移除，去重
        ids.add(0, itemId);               // 最新的放最前
        while (ids.size() > Constants.MAX_RECENT_VIEWED) {
            ids.remove(ids.size() - 1);
        }
        JSONArray array = new JSONArray();
        for (Long id : ids) {
            array.put(id);
        }
        sp.edit().putString(Constants.SP_RECENT_VIEWED, array.toString()).apply();
    }

    public void clearRecentViewed() {
        sp.edit().putString(Constants.SP_RECENT_VIEWED, "[]").apply();
    }

    // ==================== 聊天记录（最多 20 条） ====================
    /** 聊天记录条目：role 为 user / bot */
    public static class ChatRecord {
        public final String role;
        public final String content;

        public ChatRecord(String role, String content) {
            this.role = role;
            this.content = content;
        }
    }

    /** 返回聊天记录的 JSON 数组字符串，形如 [{"role":"user","content":"..."}] */
    public String getChatHistory() {
        return sp.getString(Constants.SP_CHAT_HISTORY, "[]");
    }

    /** 读取全部聊天记录，解析失败返回空列表 */
    public List<ChatRecord> getChatRecords() {
        List<ChatRecord> records = new ArrayList<>();
        String json = sp.getString(Constants.SP_CHAT_HISTORY, "[]");
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                String role = obj.optString("role", "bot");
                String content = obj.optString("content", "");
                records.add(new ChatRecord(role, content));
            }
        } catch (JSONException e) {
            // 解析失败按空列表处理
        }
        return records;
    }

    /** 追加一条聊天记录，超出 20 条时丢弃最早的一条 */
    public void addChatRecord(String role, String content) {
        JSONArray array;
        try {
            array = new JSONArray(sp.getString(Constants.SP_CHAT_HISTORY, "[]"));
        } catch (JSONException e) {
            array = new JSONArray();
        }
        try {
            JSONObject obj = new JSONObject();
            obj.put("role", role);
            obj.put("content", content);
            array.put(obj);
        } catch (JSONException e) {
            return; // 构造失败则不写入
        }
        while (array.length() > Constants.MAX_CHAT_HISTORY) {
            array.remove(0);
        }
        sp.edit().putString(Constants.SP_CHAT_HISTORY, array.toString()).apply();
    }

    public void clearChatHistory() {
        sp.edit().putString(Constants.SP_CHAT_HISTORY, "[]").apply();
    }
}
