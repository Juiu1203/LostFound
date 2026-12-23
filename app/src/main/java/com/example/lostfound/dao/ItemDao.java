package com.example.lostfound.dao;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.lostfound.db.DbHelper;
import com.example.lostfound.model.Item;
import com.example.lostfound.util.Constants;
import com.example.lostfound.util.ImageUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 失物/招领信息表数据访问对象：负责 item 表的增删改查与组合查询。
 * 所有查询均使用参数化（? + selectionArgs），避免 SQL 注入。
 */
public class ItemDao {

    private final DbHelper dbHelper;
    private final Context appContext;

    public ItemDao(Context context) {
        this.appContext = context.getApplicationContext();
        this.dbHelper = DbHelper.getInstance(context);
    }

    /** 新增一条信息，返回新行主键 */
    public long insertItem(Item item) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        return db.insert(Constants.TABLE_ITEM, null, itemToValues(item));
    }

    /** 按 id 修改一条信息，返回受影响行数 */
    public int updateItem(Item item) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        return db.update(Constants.TABLE_ITEM, itemToValues(item), "id = ?",
                new String[]{String.valueOf(item.getId())});
    }

    /** 按 id 删除一条信息，返回受影响行数；同时清理该条关联的本地物品照片文件 */
    public int deleteItem(long id) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        String photoPath = null;
        Cursor cursor = db.rawQuery(
                "SELECT photo_path FROM " + Constants.TABLE_ITEM + " WHERE id = ?",
                new String[]{String.valueOf(id)});
        if (cursor.moveToFirst()) {
            photoPath = cursor.getString(0);
        }
        cursor.close();

        int rows = db.delete(Constants.TABLE_ITEM, "id = ?",
                new String[]{String.valueOf(id)});
        if (rows > 0) {
            // 仅删除位于应用 item_photos 目录内的文件，内置占位图/外部路径不删
            ImageUtils.deletePhotoFile(appContext, photoPath);
        }
        return rows;
    }

    /** 按 id 查询单条信息，不存在返回 null */
    public Item queryById(long id) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT * FROM " + Constants.TABLE_ITEM + " WHERE id = ?",
                new String[]{String.valueOf(id)});
        Item item = null;
        if (cursor.moveToFirst()) {
            item = cursorToItem(cursor);
        }
        cursor.close();
        return item;
    }

    /** 查询全部信息，按发布时间（新→旧）排序 */
    public List<Item> queryAll() {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT * FROM " + Constants.TABLE_ITEM +
                        " ORDER BY publish_time DESC, id DESC",
                null);
        List<Item> list = new ArrayList<>();
        while (cursor.moveToNext()) {
            list.add(cursorToItem(cursor));
        }
        cursor.close();
        return list;
    }

    /** 关键词搜索：标题或描述 LIKE 模糊匹配 */
    public List<Item> searchByKeyword(String keyword) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String like = "%" + keyword + "%";
        Cursor cursor = db.rawQuery(
                "SELECT * FROM " + Constants.TABLE_ITEM +
                        " WHERE title LIKE ? OR description LIKE ?" +
                        " ORDER BY publish_time DESC, id DESC",
                new String[]{like, like});
        List<Item> list = new ArrayList<>();
        while (cursor.moveToNext()) {
            list.add(cursorToItem(cursor));
        }
        cursor.close();
        return list;
    }

    /** 组合筛选：类型 + 状态 + 类别，任一为空表示该条件不过滤 */
    public List<Item> filterByTypeAndStatus(String type, String status, String category) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        StringBuilder where = new StringBuilder();
        List<String> args = new ArrayList<>();

        if (type != null && !type.isEmpty()) {
            where.append("type = ?");
            args.add(type);
        }
        if (status != null && !status.isEmpty()) {
            if (where.length() > 0) where.append(" AND ");
            where.append("status = ?");
            args.add(status);
        }
        if (category != null && !category.isEmpty()) {
            if (where.length() > 0) where.append(" AND ");
            where.append("category = ?");
            args.add(category);
        }

        String sql = "SELECT * FROM " + Constants.TABLE_ITEM;
        if (where.length() > 0) {
            sql += " WHERE " + where;
        }
        sql += " ORDER BY publish_time DESC, id DESC";

        Cursor cursor = db.rawQuery(sql, args.toArray(new String[0]));
        List<Item> list = new ArrayList<>();
        while (cursor.moveToNext()) {
            list.add(cursorToItem(cursor));
        }
        cursor.close();
        return list;
    }

    /** 按类型筛选（寻物/招领） */
    public List<Item> filterByType(String type) {
        return filterByTypeAndStatus(type, null, null);
    }

    /** 按状态筛选（待认领/已找回） */
    public List<Item> filterByStatus(String status) {
        return filterByTypeAndStatus(null, status, null);
    }

    /** 按类别筛选 */
    public List<Item> filterByCategory(String category) {
        return filterByTypeAndStatus(null, null, category);
    }

    /** 统计某状态下的信息条数 */
    public int countByStatus(String status) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT COUNT(*) FROM " + Constants.TABLE_ITEM + " WHERE status = ?",
                new String[]{status});
        int count = 0;
        if (cursor.moveToFirst()) {
            count = cursor.getInt(0);
        }
        cursor.close();
        return count;
    }

    /** 统计某用户发布的信息条数 */
    public int countByUserId(long userId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT COUNT(*) FROM " + Constants.TABLE_ITEM + " WHERE user_id = ?",
                new String[]{String.valueOf(userId)});
        int count = 0;
        if (cursor.moveToFirst()) {
            count = cursor.getInt(0);
        }
        cursor.close();
        return count;
    }

    /** 查询某用户发布的所有信息 */
    public List<Item> queryMyItems(long userId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT * FROM " + Constants.TABLE_ITEM + " WHERE user_id = ?" +
                        " ORDER BY publish_time DESC, id DESC",
                new String[]{String.valueOf(userId)});
        List<Item> list = new ArrayList<>();
        while (cursor.moveToNext()) {
            list.add(cursorToItem(cursor));
        }
        cursor.close();
        return list;
    }

    /** 查询最新 limit 条信息（主界面预览用） */
    public List<Item> getLatestItems(int limit) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT * FROM " + Constants.TABLE_ITEM + " ORDER BY id DESC LIMIT ?",
                new String[]{String.valueOf(limit)});
        List<Item> list = new ArrayList<>();
        while (cursor.moveToNext()) {
            list.add(cursorToItem(cursor));
        }
        cursor.close();
        return list;
    }

    /** Item → ContentValues */
    private ContentValues itemToValues(Item item) {
        ContentValues values = new ContentValues();
        values.put("type", item.getType());
        values.put("category", item.getCategory());
        values.put("title", item.getTitle());
        values.put("description", item.getDescription());
        values.put("location", item.getLocation());
        values.put("contact", item.getContact());
        values.put("publish_time", item.getPublishTime());
        values.put("status", item.getStatus());
        values.put("user_id", item.getUserId());
        String photoPath = item.getPhotoPath();
        values.put("photo_path", photoPath == null ? "" : photoPath);
        return values;
    }

    /** Cursor → Item */
    private Item cursorToItem(Cursor cursor) {
        Item item = new Item();
        item.setId(cursor.getLong(cursor.getColumnIndexOrThrow("id")));
        item.setType(cursor.getString(cursor.getColumnIndexOrThrow("type")));
        item.setCategory(cursor.getString(cursor.getColumnIndexOrThrow("category")));
        item.setTitle(cursor.getString(cursor.getColumnIndexOrThrow("title")));
        item.setDescription(cursor.getString(cursor.getColumnIndexOrThrow("description")));
        item.setLocation(cursor.getString(cursor.getColumnIndexOrThrow("location")));
        item.setContact(cursor.getString(cursor.getColumnIndexOrThrow("contact")));
        item.setPublishTime(cursor.getString(cursor.getColumnIndexOrThrow("publish_time")));
        item.setStatus(cursor.getString(cursor.getColumnIndexOrThrow("status")));
        item.setUserId(cursor.getLong(cursor.getColumnIndexOrThrow("user_id")));
        int photoIndex = cursor.getColumnIndex("photo_path");
        item.setPhotoPath(photoIndex >= 0 ? cursor.getString(photoIndex) : "");
        return item;
    }
}
