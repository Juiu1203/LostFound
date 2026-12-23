package com.example.lostfound.model;

/**
 * 失物/招领信息实体，对应 item 表。
 */
public class Item {

    private long id;            // 主键，自增
    private String type;        // lost 寻物 / found 招领
    private String category;    // 证件/电子产品/书籍/生活用品/其他
    private String title;       // 标题
    private String description; // 描述
    private String location;    // 地点
    private String contact;     // 联系方式
    private String publishTime; // 发布时间 yyyy-MM-dd HH:mm
    private String status;      // pending 待认领 / resolved 已找回(已完成)
    private long userId;        // 发布者 user 表主键
    private String photoPath = ""; // 本地物品照片路径，无照片为空字符串
    private String publisherName; // 非持久化：发布者昵称（仅列表展示用，不存数据库）

    // 无参构造
    public Item() {
    }

    // 全参构造（兼容旧调用，photoPath 默认空字符串）
    public Item(long id, String type, String category, String title, String description,
                String location, String contact, String publishTime, String status, long userId) {
        this(id, type, category, title, description, location, contact,
                publishTime, status, userId, "");
    }

    // 含照片路径的全参构造
    public Item(long id, String type, String category, String title, String description,
                String location, String contact, String publishTime, String status,
                long userId, String photoPath) {
        this.id = id;
        this.type = type;
        this.category = category;
        this.title = title;
        this.description = description;
        this.location = location;
        this.contact = contact;
        this.publishTime = publishTime;
        this.status = status;
        this.userId = userId;
        this.photoPath = photoPath == null ? "" : photoPath;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public String getContact() {
        return contact;
    }

    public void setContact(String contact) {
        this.contact = contact;
    }

    public String getPublishTime() {
        return publishTime;
    }

    public void setPublishTime(String publishTime) {
        this.publishTime = publishTime;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public long getUserId() {
        return userId;
    }

    public void setUserId(long userId) {
        this.userId = userId;
    }

    public String getPhotoPath() {
        return photoPath;
    }

    public void setPhotoPath(String photoPath) {
        this.photoPath = photoPath == null ? "" : photoPath;
    }

    public String getPublisherName() {
        return publisherName;
    }

    public void setPublisherName(String publisherName) {
        this.publisherName = publisherName;
    }
}
