package com.example.lostfound.model;

/**
 * 用户实体，对应 user 表。
 */
public class User {

    private long id;             // 主键，自增
    private String nickname;     // 昵称
    private String contact;      // 联系方式
    private String account = "";       // 登录账号
    private String passwordHash = "";  // SHA-256 密码哈希（不存明文）

    // 无参构造（DAO / JSON 反序列化需要）
    public User() {
    }

    // 兼容旧调用：仅 id/nickname/contact
    public User(long id, String nickname, String contact) {
        this.id = id;
        this.nickname = nickname;
        this.contact = contact;
    }

    // 含账号与密码哈希的全参构造
    public User(long id, String nickname, String contact, String account, String passwordHash) {
        this.id = id;
        this.nickname = nickname;
        this.contact = contact;
        this.account = account == null ? "" : account;
        this.passwordHash = passwordHash == null ? "" : passwordHash;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getNickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }

    public String getContact() {
        return contact;
    }

    public void setContact(String contact) {
        this.contact = contact;
    }

    public String getAccount() {
        return account;
    }

    public void setAccount(String account) {
        this.account = account == null ? "" : account;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash == null ? "" : passwordHash;
    }
}
