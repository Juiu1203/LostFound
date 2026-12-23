package com.example.lostfound.dao;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.lostfound.db.DbHelper;
import com.example.lostfound.model.User;
import com.example.lostfound.util.Constants;
import com.example.lostfound.util.PasswordUtils;

/**
 * 用户表数据访问对象：负责 user 表的增删改查、登录与注册。
 * 密码只以 SHA-256 哈希形式存储和比对，不保存明文。
 */
public class UserDao {

    private final DbHelper dbHelper;

    public UserDao(Context context) {
        this.dbHelper = DbHelper.getInstance(context);
    }

    /** 新增用户，返回新行主键（兼容旧调用，账号/密码哈希可为空） */
    public long insertUser(User user) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("nickname", user.getNickname());
        values.put("contact", user.getContact());
        values.put("account", user.getAccount() == null ? "" : user.getAccount());
        values.put("password_hash", user.getPasswordHash() == null ? "" : user.getPasswordHash());
        return db.insert(Constants.TABLE_USER, null, values);
    }

    /** 按 id 查询用户，不存在返回 null */
    public User getUserById(long id) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT * FROM " + Constants.TABLE_USER + " WHERE id = ?",
                new String[]{String.valueOf(id)});
        User user = null;
        if (cursor.moveToFirst()) {
            user = cursorToUser(cursor);
        }
        cursor.close();
        return user;
    }

    /** 查询第一条用户记录，不存在返回 null */
    public User getFirstUser() {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT * FROM " + Constants.TABLE_USER + " ORDER BY id ASC LIMIT 1",
                null);
        User user = null;
        if (cursor.moveToFirst()) {
            user = cursorToUser(cursor);
        }
        cursor.close();
        return user;
    }

    /** 按账号查询用户，不存在返回 null；空账号直接返回 null */
    public User queryByAccount(String account) {
        if (account == null || account.trim().isEmpty()) {
            return null;
        }
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT * FROM " + Constants.TABLE_USER + " WHERE account = ? LIMIT 1",
                new String[]{account.trim()});
        User user = null;
        if (cursor.moveToFirst()) {
            user = cursorToUser(cursor);
        }
        cursor.close();
        return user;
    }

    /**
     * 注册新用户：账号已存在返回 -1；成功返回新用户 id。
     * passwordHash 必须是 SHA-256 哈希（调用方使用 PasswordUtils.hashPassword 生成）。
     */
    public long registerUser(String account, String passwordHash, String nickname, String contact) {
        if (account == null || account.trim().isEmpty()
                || passwordHash == null || passwordHash.trim().isEmpty()) {
            return -1;
        }
        String trimmedAccount = account.trim();
        if (queryByAccount(trimmedAccount) != null) {
            return -1;
        }
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("account", trimmedAccount);
        values.put("password_hash", passwordHash);
        values.put("nickname", nickname == null ? "" : nickname.trim());
        values.put("contact", contact == null ? "" : contact.trim());
        return db.insert(Constants.TABLE_USER, null, values);
    }

    /** 登录：账号与密码哈希同时匹配返回 User，否则返回 null */
    public User login(String account, String passwordHash) {
        if (account == null || account.trim().isEmpty()
                || passwordHash == null || passwordHash.isEmpty()) {
            return null;
        }
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT * FROM " + Constants.TABLE_USER
                        + " WHERE account = ? AND password_hash = ? LIMIT 1",
                new String[]{account.trim(), passwordHash});
        User user = null;
        if (cursor.moveToFirst()) {
            user = cursorToUser(cursor);
        }
        cursor.close();
        return user;
    }

    /** 按 id 修改用户昵称与联系方式，返回受影响行数（不改账号与密码） */
    public int updateUser(User user) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("nickname", user.getNickname());
        values.put("contact", user.getContact());
        return db.update(Constants.TABLE_USER, values, "id = ?",
                new String[]{String.valueOf(user.getId())});
    }

    /** 修改指定用户的密码哈希，返回受影响行数 */
    public int updateUserPasswordHash(long userId, String passwordHash) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("password_hash", passwordHash == null ? "" : passwordHash);
        return db.update(Constants.TABLE_USER, values, "id = ?",
                new String[]{String.valueOf(userId)});
    }

    /** 确保存在一个默认用户并返回其 id（不存在则新建） */
    public long ensureDefaultUser() {
        User first = getFirstUser();
        if (first != null) {
            return first.getId();
        }
        User user = new User();
        user.setNickname("小黄同学");
        user.setContact("13800000000");
        user.setAccount("xiaohuang");
        user.setPasswordHash(PasswordUtils.hashPassword("123456"));
        return insertUser(user);
    }

    /** Cursor → User（account / password_hash 缺失时安全回退空字符串） */
    private User cursorToUser(Cursor cursor) {
        User user = new User();
        user.setId(cursor.getLong(cursor.getColumnIndexOrThrow("id")));
        user.setNickname(cursor.getString(cursor.getColumnIndexOrThrow("nickname")));
        user.setContact(cursor.getString(cursor.getColumnIndexOrThrow("contact")));
        int accountIndex = cursor.getColumnIndex("account");
        if (accountIndex >= 0 && !cursor.isNull(accountIndex)) {
            user.setAccount(cursor.getString(accountIndex));
        }
        int hashIndex = cursor.getColumnIndex("password_hash");
        if (hashIndex >= 0 && !cursor.isNull(hashIndex)) {
            user.setPasswordHash(cursor.getString(hashIndex));
        }
        return user;
    }
}
