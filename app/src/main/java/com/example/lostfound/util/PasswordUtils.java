package com.example.lostfound.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * 密码工具类：使用 SHA-256 生成十六进制哈希，数据库中不保存明文密码。
 */
public final class PasswordUtils {

    private PasswordUtils() {
        // 工具类禁止实例化
    }

    /** 对明文密码做 SHA-256，返回小写十六进制字符串；空值返回空字符串 */
    public static String hashPassword(String raw) {
        if (raw == null) {
            return "";
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format(Locale.US, "%02x", b & 0xff));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            // 标准 JDK/Android 均支持 SHA-256，理论上不会走到这里
            return "";
        }
    }
}
