package com.example.lostfound.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.example.lostfound.util.Constants;
import com.example.lostfound.util.PasswordUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 数据库帮助类：负责建库、建表、外键开启、插入种子数据。
 * 使用单例，保证全局只有一个连接入口。
 */
public class DbHelper extends SQLiteOpenHelper {

    // 建表 DDL：用户表
    private static final String CREATE_TABLE_USER =
            "CREATE TABLE " + Constants.TABLE_USER + " (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "nickname TEXT, " +
                    "contact TEXT, " +
                    "account TEXT DEFAULT '', " +
                    "password_hash TEXT DEFAULT '')";

    // 建表 DDL：失物/招领信息表（user_id 外键关联 user.id）
    private static final String CREATE_TABLE_ITEM =
            "CREATE TABLE " + Constants.TABLE_ITEM + " (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "type TEXT, " +
                    "category TEXT, " +
                    "title TEXT, " +
                    "description TEXT, " +
                    "location TEXT, " +
                    "contact TEXT, " +
                    "publish_time TEXT, " +
                    "status TEXT, " +
                    "user_id INTEGER, " +
                    "photo_path TEXT DEFAULT '', " +
                    "FOREIGN KEY(user_id) REFERENCES " + Constants.TABLE_USER + "(id))";

    private static final String SEED_PHOTO_ASSET_DIR = "seed_photos";
    private static final String SEED_PHOTO_LOCAL_DIR = "seed_photos";

    private static DbHelper instance;
    private final Context appContext;

    /** 获取单例（使用 applicationContext，避免内存泄漏） */
    public static synchronized DbHelper getInstance(Context context) {
        if (instance == null) {
            instance = new DbHelper(context.getApplicationContext());
        }
        return instance;
    }

    private DbHelper(Context context) {
        super(context, Constants.DB_NAME, null, Constants.DB_VERSION);
        this.appContext = context.getApplicationContext();
    }

    @Override
    public void onOpen(SQLiteDatabase db) {
        super.onOpen(db);
        // 每次打开数据库时兜底：复制种子照片并按需回填 photo_path（已存在/用户照片不覆盖）
        ensureSeedPhotos(db);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        // 开启外键约束
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        // 先建 user 表，再建 item 表（item 外键引用 user）
        db.execSQL(CREATE_TABLE_USER);
        db.execSQL(CREATE_TABLE_ITEM);
        insertSeedData(db);
        // 首次建库为种子用户补默认登录凭据（仅当 account 为空时更新）
        ensureSeedCredentials(db);
    }

    /**
     * 增量升级，不删表重建：
     *   1 → 2：补充/修正权限演示种子数据；
     *   2 → 3：item 表新增 photo_path 字段（默认空字符串）；
     *   3 → 4：user 表新增 account / password_hash 字段，并为种子用户补默认登录凭据。
     */
    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            migrateToV2(db);
        }
        if (oldVersion < 3) {
            // ALTER TABLE 增量加列，保留已有数据，旧记录 photo_path 默认为 ''
            db.execSQL("ALTER TABLE " + Constants.TABLE_ITEM
                    + " ADD COLUMN photo_path TEXT DEFAULT ''");
        }
        if (oldVersion < 4) {
            // 保留已有 item / user 数据，仅增量加列
            db.execSQL("ALTER TABLE " + Constants.TABLE_USER
                    + " ADD COLUMN account TEXT DEFAULT ''");
            db.execSQL("ALTER TABLE " + Constants.TABLE_USER
                    + " ADD COLUMN password_hash TEXT DEFAULT ''");
            // 为内置演示账号补默认凭据（仅当 account 为空时更新，不覆盖用户已注册账号）
            ensureSeedCredentials(db);
        }
    }

    /**
     * 给种子用户补默认登录凭据（仅当 account 为空时更新）：
     *   id=1 小黄同学：xiaohuang / 123456
     *   id=2 林同学：lin / 123456
     * 数据库只保存 SHA-256 哈希，不存明文密码。
     */
    private void ensureSeedCredentials(SQLiteDatabase db) {
        String defaultHash = PasswordUtils.hashPassword("123456");
        ensureSeedAccount(db, 1L, "xiaohuang", defaultHash);
        ensureSeedAccount(db, 2L, "lin", defaultHash);
    }

    private void ensureSeedAccount(SQLiteDatabase db, long id, String account, String passwordHash) {
        ContentValues values = new ContentValues();
        values.put("account", account);
        values.put("password_hash", passwordHash);
        db.update(Constants.TABLE_USER, values,
                "id = ? AND (account IS NULL OR account = '')",
                new String[]{String.valueOf(id)});
    }

    /**
     * 种子物品照片接入：
     * 1) 把 assets/seed_photos/ 下的照片复制到 getFilesDir()/seed_photos/，目标文件存在时不重复覆盖；
     * 2) 仅当对应种子记录 photo_path 为空时回填复制后的本地绝对路径，不覆盖用户自己上传的照片；
     * 3) 通过 onOpen 兜底，旧数据库无需卸载重装即可补全。
     */
    private void ensureSeedPhotos(SQLiteDatabase db) {
        if (appContext == null) {
            return;
        }
        File targetDir = new File(appContext.getFilesDir(), SEED_PHOTO_LOCAL_DIR);
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            return;
        }

        Map<String, String> seedMapping = new LinkedHashMap<>();
        seedMapping.put("捡到一串钥匙", "seed_keys.jpg");
        seedMapping.put("捡到一张校园卡", "seed_card.jpg");
        seedMapping.put("丢失《数据结构》课本", "seed_book.jpg");

        for (Map.Entry<String, String> entry : seedMapping.entrySet()) {
            File target = new File(targetDir, entry.getValue());
            if (!target.exists() || target.length() == 0) {
                copyAssetFile(SEED_PHOTO_ASSET_DIR + "/" + entry.getValue(), target);
            }
            if (!target.exists() || target.length() == 0) {
                continue;
            }
            ContentValues values = new ContentValues();
            values.put("photo_path", target.getAbsolutePath());
            db.update(Constants.TABLE_ITEM, values,
                    "title = ? AND (photo_path IS NULL OR photo_path = '')",
                    new String[]{entry.getKey()});
        }
    }

    /** 复制 assets 文件到应用内部目录，失败时清理半成品文件 */
    private void copyAssetFile(String assetPath, File target) {
        try (InputStream in = appContext.getAssets().open(assetPath);
             FileOutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[8192];
            int len;
            while ((len = in.read(buffer)) > 0) {
                out.write(buffer, 0, len);
            }
            out.flush();
        } catch (Exception e) {
            if (target.exists()) {
                target.delete();
            }
        }
    }

    /**
     * 首次建库种子数据：
     *   id=1 小黄同学（当前本地默认用户）
     *   id=2 林同学（用于演示非本人只读）
     */
    private void insertSeedData(SQLiteDatabase db) {
        // 1. 用户：小黄同学（本人）与林同学（非本人）
        insertSeedUser(db, 1, "小黄同学", "13800000000");
        insertSeedUser(db, 2, "林同学", "13900000000");

        // 2. 本人（userId=1）发布：寻物 · 电子产品 · 待认领
        insertSeedItem(db, Constants.TYPE_LOST, "电子产品", "遗失一副蓝牙耳机",
                "白色耳机，装在深蓝色保护套里，可能在图书馆三楼掉落。",
                "图书馆三楼", "13800000000", "2026-12-17 09:30",
                Constants.STATUS_PENDING, 1);

        // 3. 本人（userId=1）发布：寻物 · 书籍 · 已找回（演示本人编辑/删除）
        insertSeedItem(db, Constants.TYPE_LOST, "书籍", "丢失《数据结构》课本",
                "封面贴有绿色便签，落在主楼A201教室。",
                "主楼A201", "13800000000", "2026-12-15 14:05",
                Constants.STATUS_RESOLVED, 1);

        // 4. 林同学（userId=2）发布：招领 · 证件 · 待认领（演示非本人只读）
        insertSeedItem(db, Constants.TYPE_FOUND, "证件", "捡到一张校园卡",
                "在二食堂门口捡到，卡主姓李，请失主尽快联系认领。",
                "二食堂门口", "13900000000", "2026-12-16 18:20",
                Constants.STATUS_PENDING, 2);

        // 5. 林同学（userId=2）发布：招领 · 生活用品 · 待认领（演示非本人只读）
        insertSeedItem(db, Constants.TYPE_FOUND, "生活用品", "捡到一串钥匙",
                "在操场看台捡到一串钥匙，挂着蓝色挂绳，请失主尽快联系认领。",
                "操场看台", "13900000000", "2026-12-17 12:10",
                Constants.STATUS_PENDING, 2);
    }

    /**
     * 1 → 2 升级迁移：
     * 1) 确保 user 表存在 id=1 小黄同学、id=2 林同学（已存在则不覆盖用户资料）；
     * 2) 将“捡到一张校园卡”归属到林同学（id=2），并补齐/修正本人与非本人种子信息，
     *    保证旧库升级后也能演示“本人可编辑 / 非本人只读”。
     */
    private void migrateToV2(SQLiteDatabase db) {
        ensureSeedUser(db, 1, "小黄同学", "13800000000");
        ensureSeedUser(db, 2, "林同学", "13900000000");

        // 本人种子：修正《数据结构》课本归属小黄同学（id=1）
        ContentValues ownValues = new ContentValues();
        ownValues.put("user_id", 1);
        db.update(Constants.TABLE_ITEM, ownValues, "title = ?",
                new String[]{"丢失《数据结构》课本"});
        if (!itemTitleExists(db, "丢失《数据结构》课本")) {
            insertSeedItem(db, Constants.TYPE_LOST, "书籍", "丢失《数据结构》课本",
                    "封面贴有绿色便签，落在主楼A201教室。",
                    "主楼A201", "13800000000", "2026-12-15 14:05",
                    Constants.STATUS_RESOLVED, 1);
        }

        // 非本人种子：修正“捡到一张校园卡”归属林同学（id=2）
        ContentValues otherValues = new ContentValues();
        otherValues.put("user_id", 2);
        db.update(Constants.TABLE_ITEM, otherValues, "title = ?",
                new String[]{"捡到一张校园卡"});
        if (!itemTitleExists(db, "捡到一张校园卡")) {
            insertSeedItem(db, Constants.TYPE_FOUND, "证件", "捡到一张校园卡",
                    "在二食堂门口捡到，卡主姓李，请失主尽快联系认领。",
                    "二食堂门口", "13900000000", "2026-12-16 18:20",
                    Constants.STATUS_PENDING, 2);
        }
        if (!itemTitleExists(db, "捡到一串钥匙")) {
            insertSeedItem(db, Constants.TYPE_FOUND, "生活用品", "捡到一串钥匙",
                    "在操场看台捡到一串钥匙，挂着蓝色挂绳，请失主尽快联系认领。",
                    "操场看台", "13900000000", "2026-12-17 12:10",
                    Constants.STATUS_PENDING, 2);
        }
    }

    private void insertSeedUser(SQLiteDatabase db, long id, String nickname, String contact) {
        ContentValues values = new ContentValues();
        values.put("id", id);
        values.put("nickname", nickname);
        values.put("contact", contact);
        db.insert(Constants.TABLE_USER, null, values);
    }

    private void ensureSeedUser(SQLiteDatabase db, long id, String nickname, String contact) {
        Cursor cursor = db.rawQuery(
                "SELECT id FROM " + Constants.TABLE_USER + " WHERE id = ?",
                new String[]{String.valueOf(id)});
        boolean exists = cursor.moveToFirst();
        cursor.close();
        if (!exists) {
            insertSeedUser(db, id, nickname, contact);
        }
    }

    private boolean itemTitleExists(SQLiteDatabase db, String title) {
        Cursor cursor = db.rawQuery(
                "SELECT id FROM " + Constants.TABLE_ITEM + " WHERE title = ?",
                new String[]{title});
        boolean exists = cursor.moveToFirst();
        cursor.close();
        return exists;
    }

    private void insertSeedItem(SQLiteDatabase db, String type, String category, String title,
                                String description, String location, String contact,
                                String publishTime, String status, long userId) {
        ContentValues values = new ContentValues();
        values.put("type", type);
        values.put("category", category);
        values.put("title", title);
        values.put("description", description);
        values.put("location", location);
        values.put("contact", contact);
        values.put("publish_time", publishTime);
        values.put("status", status);
        values.put("user_id", userId);
        db.insert(Constants.TABLE_ITEM, null, values);
    }
}
