package com.example.lostfound.util;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Environment;

import com.example.lostfound.db.DbHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 本地备份工具：导出/导入 user 表与 item 表全部数据为 JSON。
 * 备份文件存放在应用专属外部目录 getExternalFilesDir(DIRECTORY_DOCUMENTS)，
 * 不需要申请外部存储危险权限。
 */
public class BackupManager {

    private static final String BACKUP_PREFIX = "lostfound_backup_";
    private static final String BACKUP_SUFFIX = ".json";

    private final Context context;
    private final DbHelper dbHelper;

    /** 备份操作结果 */
    public static class Result {
        public final boolean success;
        public final String fileName;
        public final String errorMessage;
        public final int userCount;
        public final int itemCount;

        private Result(boolean success, String fileName, String errorMessage,
                       int userCount, int itemCount) {
            this.success = success;
            this.fileName = fileName;
            this.errorMessage = errorMessage;
            this.userCount = userCount;
            this.itemCount = itemCount;
        }

        public static Result ok(String fileName, int userCount, int itemCount) {
            return new Result(true, fileName, null, userCount, itemCount);
        }

        public static Result fail(String errorMessage) {
            return new Result(false, null, errorMessage, 0, 0);
        }
    }

    public BackupManager(Context context) {
        this.context = context.getApplicationContext();
        this.dbHelper = DbHelper.getInstance(context);
    }

    /** 应用专属备份目录（无需存储权限） */
    public File getBackupDir() {
        return context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
    }

    /** 最近一次备份文件，没有则返回 null */
    public File getLatestBackupFile() {
        File dir = getBackupDir();
        if (dir == null || !dir.exists()) {
            return null;
        }
        File[] files = dir.listFiles((d, name) ->
                name.startsWith(BACKUP_PREFIX) && name.endsWith(BACKUP_SUFFIX));
        if (files == null || files.length == 0) {
            return null;
        }
        // 文件名包含 yyyyMMdd_HHmmss 时间戳，按名称排序即可定位最新备份
        File latest = null;
        for (File file : files) {
            if (latest == null || file.getName().compareTo(latest.getName()) > 0) {
                latest = file;
            }
        }
        return latest;
    }

    /**
     * 导出 user 与 item 表全部数据到 JSON 文件：
     * lostfound_backup_yyyyMMdd_HHmmss.json
     */
    public Result exportBackup() {
        File dir = getBackupDir();
        if (dir == null) {
            return Result.fail("外部存储不可用，无法导出备份");
        }
        if (!dir.exists() && !dir.mkdirs()) {
            return Result.fail("无法创建备份目录");
        }

        try {
            SQLiteDatabase db = dbHelper.getReadableDatabase();
            JSONArray users = readUsers(db);
            JSONArray items = readItems(db);

            Date now = new Date();
            JSONObject root = new JSONObject();
            root.put("export_time",
                    new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(now));
            root.put("users", users);
            root.put("items", items);

            String fileName = BACKUP_PREFIX
                    + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(now)
                    + BACKUP_SUFFIX;
            File file = new File(dir, fileName);
            try (FileOutputStream fos = new FileOutputStream(file)) {
                fos.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            return Result.ok(fileName, users.length(), items.length());
        } catch (Exception e) {
            return Result.fail("导出失败：" + e.getMessage());
        }
    }

    /** 导入最近一次导出的备份文件（覆盖当前数据） */
    public Result importLatestBackup() {
        File latest = getLatestBackupFile();
        if (latest == null) {
            return Result.fail("未找到备份文件，请先导出备份");
        }
        return importFromFile(latest);
    }

    /** 从指定 JSON 文件导入并覆盖当前数据 */
    public Result importFromFile(File file) {
        if (file == null || !file.exists()) {
            return Result.fail("未找到备份文件，请先导出备份");
        }

        String content;
        try {
            content = readFile(file);
        } catch (IOException e) {
            return Result.fail("读取备份文件失败：" + e.getMessage());
        }

        JSONArray users;
        JSONArray items;
        try {
            JSONObject root = new JSONObject(content);
            users = root.optJSONArray("users");
            items = root.optJSONArray("items");
            if (users == null || items == null) {
                return Result.fail("备份文件格式错误，缺少 users 或 items 数据");
            }
        } catch (JSONException e) {
            return Result.fail("备份文件格式错误，无法解析 JSON");
        }

        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            // 导入方案：清空旧数据后按原 id 插入。
            // 1) 先删子表 item 再删父表 user，避免外键约束失败；
            // 2) 先插入 user（保留原 id），再插入 item（保留原 id 与原 user_id），
            //    清空后原 id 不会与目标库已有主键冲突，关联关系保持不变。
            db.delete(Constants.TABLE_ITEM, null, null);
            db.delete(Constants.TABLE_USER, null, null);

            Set<Long> importedUserIds = new HashSet<>();
            int userCount = 0;
            for (int i = 0; i < users.length(); i++) {
                JSONObject u = users.optJSONObject(i);
                if (u == null) {
                    throw new JSONException("users[" + i + "] 格式错误");
                }
                long id = u.optLong("id", -1);
                if (id <= 0) {
                    throw new JSONException("users[" + i + "] 缺少有效 id");
                }
                String nickname = readString(u, "nickname");
                String contact = readString(u, "contact");
                String account = readString(u, "account");
                String passwordHash = readString(u, "password_hash");
                account = account == null ? "" : account.trim();
                passwordHash = passwordHash == null ? "" : passwordHash.trim();
                // 兼容旧备份（缺少 account / password_hash）：
                // 内置演示账号按 id 回填默认账号与 123456 哈希，其他用户保留空值不崩溃
                if (account.isEmpty() && id == 1L) {
                    account = "xiaohuang";
                } else if (account.isEmpty() && id == 2L) {
                    account = "lin";
                }
                if (passwordHash.isEmpty()
                        && ("xiaohuang".equals(account) || "lin".equals(account))) {
                    passwordHash = PasswordUtils.hashPassword("123456");
                }
                ContentValues cv = new ContentValues();
                cv.put("id", id);
                cv.put("nickname", nickname);
                cv.put("contact", contact);
                cv.put("account", account);
                cv.put("password_hash", passwordHash);
                db.insertOrThrow(Constants.TABLE_USER, null, cv);
                importedUserIds.add(id);
                userCount++;
            }

            // 外键映射：优先保留原 user_id；若某条 item 的 user_id 在备份 users 中
            // 不存在，则回退映射到导入的第一个用户；若备份没有任何用户，则补建默认用户。
            long fallbackUserId;
            if (!importedUserIds.isEmpty()) {
                fallbackUserId = Collections.min(importedUserIds);
            } else {
                ContentValues cv = new ContentValues();
                cv.put("nickname", "小黄同学");
                cv.put("contact", "13800000000");
                cv.put("account", "xiaohuang");
                cv.put("password_hash", PasswordUtils.hashPassword("123456"));
                fallbackUserId = db.insertOrThrow(Constants.TABLE_USER, null, cv);
            }

            int itemCount = 0;
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it == null) {
                    throw new JSONException("items[" + i + "] 格式错误");
                }
                long id = it.optLong("id", -1);
                if (id <= 0) {
                    throw new JSONException("items[" + i + "] 缺少有效 id");
                }
                long userId = it.optLong("user_id", fallbackUserId);
                if (!importedUserIds.contains(userId)) {
                    userId = fallbackUserId;
                }

                ContentValues cv = new ContentValues();
                cv.put("id", id);
                cv.put("type", readString(it, "type"));
                cv.put("category", readString(it, "category"));
                cv.put("title", readString(it, "title"));
                cv.put("description", readString(it, "description"));
                cv.put("location", readString(it, "location"));
                cv.put("contact", readString(it, "contact"));
                cv.put("publish_time", readString(it, "publish_time"));
                cv.put("status", readString(it, "status"));
                cv.put("user_id", userId);
                // 保留照片路径；若本地文件已不存在则置空，界面回退类别占位图
                String photoPath = readString(it, "photo_path");
                if (photoPath != null && !photoPath.trim().isEmpty()
                        && new File(photoPath.trim()).exists()) {
                    cv.put("photo_path", photoPath.trim());
                } else {
                    cv.put("photo_path", "");
                }
                db.insertOrThrow(Constants.TABLE_ITEM, null, cv);
                itemCount++;
            }

            db.setTransactionSuccessful();
            return Result.ok(file.getName(), userCount, itemCount);
        } catch (Exception e) {
            // 事务未标记成功会自动回滚，旧数据不会被破坏
            return Result.fail("导入失败：" + e.getMessage());
        } finally {
            db.endTransaction();
        }
    }

    /** 读取 user 表全部记录 */
    private JSONArray readUsers(SQLiteDatabase db) throws JSONException {
        JSONArray array = new JSONArray();
        Cursor cursor = db.rawQuery(
                "SELECT id, nickname, contact, account, password_hash FROM " + Constants.TABLE_USER +
                        " ORDER BY id ASC", null);
        try {
            while (cursor.moveToNext()) {
                JSONObject obj = new JSONObject();
                obj.put("id", cursor.getLong(0));
                putString(obj, "nickname", cursor, 1);
                putString(obj, "contact", cursor, 2);
                putString(obj, "account", cursor, 3);
                putString(obj, "password_hash", cursor, 4);
                array.put(obj);
            }
        } finally {
            cursor.close();
        }
        return array;
    }

    /** 读取 item 表全部记录，字段名与数据库列一致 */
    private JSONArray readItems(SQLiteDatabase db) throws JSONException {
        JSONArray array = new JSONArray();
        Cursor cursor = db.rawQuery(
                "SELECT id, type, category, title, description, location, contact," +
                        " publish_time, status, user_id, photo_path FROM " + Constants.TABLE_ITEM +
                        " ORDER BY id ASC", null);
        try {
            while (cursor.moveToNext()) {
                JSONObject obj = new JSONObject();
                obj.put("id", cursor.getLong(0));
                putString(obj, "type", cursor, 1);
                putString(obj, "category", cursor, 2);
                putString(obj, "title", cursor, 3);
                putString(obj, "description", cursor, 4);
                putString(obj, "location", cursor, 5);
                putString(obj, "contact", cursor, 6);
                putString(obj, "publish_time", cursor, 7);
                putString(obj, "status", cursor, 8);
                obj.put("user_id", cursor.getLong(9));
                putString(obj, "photo_path", cursor, 10);
                array.put(obj);
            }
        } finally {
            cursor.close();
        }
        return array;
    }

    private void putString(JSONObject obj, String key, Cursor cursor, int index)
            throws JSONException {
        if (cursor.isNull(index)) {
            obj.put(key, JSONObject.NULL);
        } else {
            obj.put(key, cursor.getString(index));
        }
    }

    private String readString(JSONObject obj, String key) {
        if (obj.isNull(key)) {
            return null;
        }
        return obj.optString(key, "");
    }

    private String readFile(File file) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (FileInputStream fis = new FileInputStream(file);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(fis, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }
}
