package com.example.lostfound.util;

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;

import com.example.lostfound.R;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * 本地头像工具：从系统图片选择器 Uri 读取并压缩图片，保存到应用内部目录
 * getFilesDir()/avatar/avatar.jpg，不申请任何存储权限。
 */
public final class AvatarUtils {

    public static final String AVATAR_DIR = "avatar";
    public static final String AVATAR_FILE = "avatar.jpg";
    public static final String AVATAR_PENDING_FILE = "avatar_pending.jpg";

    /** 压缩后长边上限（px） */
    private static final int MAX_AVATAR_SIZE = 512;
    private static final int JPEG_QUALITY = 85;

    private AvatarUtils() {
        // 工具类禁止实例化
    }

    public static File getAvatarDir(Context context) {
        return new File(context.getFilesDir(), AVATAR_DIR);
    }

    public static File getAvatarFile(Context context) {
        return new File(getAvatarDir(context), AVATAR_FILE);
    }

    public static File getPendingAvatarFile(Context context) {
        return new File(getAvatarDir(context), AVATAR_PENDING_FILE);
    }

    /** 读取 Uri 并压缩保存为正式头像 avatar.jpg，返回绝对路径；失败返回 null */
    public static String saveAvatarFromUri(Context context, Uri uri) {
        if (context == null) {
            return null;
        }
        return saveCompressed(context, uri, getAvatarFile(context));
    }

    /**
     * 选择头像后先保存为临时文件（用于资料页预览），
     * 用户点击保存时再提交为正式头像，取消/返回不覆盖原头像。
     */
    public static String savePendingAvatarFromUri(Context context, Uri uri) {
        if (context == null) {
            return null;
        }
        return saveCompressed(context, uri, getPendingAvatarFile(context));
    }

    /** 将临时头像提交为正式头像 avatar.jpg，返回正式头像绝对路径；失败返回 null */
    public static String commitPendingAvatar(Context context, String pendingPath) {
        if (context == null || pendingPath == null) {
            return null;
        }
        File src = new File(pendingPath);
        if (!src.exists()) {
            return null;
        }
        File target = getAvatarFile(context);
        File dir = target.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) {
            return null;
        }
        if (target.exists()) {
            target.delete();
        }
        if (src.renameTo(target)) {
            return target.getAbsolutePath();
        }
        // 重命名失败时退化为流复制
        try (InputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[4096];
            int len;
            while ((len = in.read(buffer)) > 0) {
                out.write(buffer, 0, len);
            }
            out.flush();
            src.delete();
            return target.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }

    /** 删除尚未提交的临时头像 */
    public static void discardPendingAvatar(String pendingPath) {
        if (pendingPath == null) {
            return;
        }
        File file = new File(pendingPath);
        if (file.exists()) {
            file.delete();
        }
    }

    /** 读取并压缩保存图片到指定目标文件，返回绝对路径；失败返回 null */
    private static String saveCompressed(Context context, Uri uri, File target) {
        if (uri == null || target == null) {
            return null;
        }
        try {
            ContentResolver resolver = context.getContentResolver();

            // 第一步：只读图片尺寸，计算采样率
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = resolver.openInputStream(uri)) {
                if (in == null) {
                    return null;
                }
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }

            int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
            int sampleSize = 1;
            while (maxSide / (sampleSize * 2) >= MAX_AVATAR_SIZE) {
                sampleSize *= 2;
            }

            // 第二步：按采样率解码，控制内存占用
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sampleSize;
            Bitmap decoded;
            try (InputStream in = resolver.openInputStream(uri)) {
                if (in == null) {
                    return null;
                }
                decoded = BitmapFactory.decodeStream(in, null, opts);
            }
            if (decoded == null) {
                return null;
            }

            // 第三步：若长边仍超过 512px 则精确缩放
            Bitmap result = decoded;
            int width = decoded.getWidth();
            int height = decoded.getHeight();
            int decodedMax = Math.max(width, height);
            if (decodedMax > MAX_AVATAR_SIZE) {
                float scale = (float) MAX_AVATAR_SIZE / decodedMax;
                int newWidth = Math.max(1, Math.round(width * scale));
                int newHeight = Math.max(1, Math.round(height * scale));
                result = Bitmap.createScaledBitmap(decoded, newWidth, newHeight, true);
                if (result != decoded) {
                    decoded.recycle();
                }
            }

            File dir = target.getParentFile();
            if (dir != null && !dir.exists() && !dir.mkdirs()) {
                result.recycle();
                return null;
            }
            boolean compressed;
            try (FileOutputStream fos = new FileOutputStream(target)) {
                compressed = result.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos);
                fos.flush();
            }
            result.recycle();
            return compressed ? target.getAbsolutePath() : null;
        } catch (Exception e) {
            return null;
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * 加载本地头像到 ImageView：优先读取 SpUtils 中保存的头像路径，
     * 无头像或读取失败时显示默认黄色圆形占位。
     */
    public static void loadAvatar(Context context, ImageView imageView) {
        if (context == null || imageView == null) {
            return;
        }
        String path = new SpUtils(context).getAvatarPath();
        if (path != null && !path.trim().isEmpty()) {
            File file = new File(path);
            if (file.exists() && loadAvatarFile(context, imageView, file)) {
                return;
            }
        }
        applyDefaultAvatar(context, imageView);
    }

    /** 加载指定图片文件为圆形头像，成功返回 true */
    public static boolean loadAvatarFile(Context context, ImageView imageView, File file) {
        if (context == null || imageView == null || file == null || !file.exists()) {
            return false;
        }
        try {
            Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (bitmap == null) {
                return false;
            }
            RoundedBitmapDrawable drawable =
                    RoundedBitmapDrawableFactory.create(imageView.getResources(), bitmap);
            drawable.setCircular(true);
            imageView.setPadding(0, 0, 0, 0);
            imageView.setBackground(null);
            imageView.setImageTintList(null);
            imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            imageView.setImageDrawable(drawable);
            return true;
        } catch (Exception e) {
            return false;
        } catch (OutOfMemoryError e) {
            return false;
        }
    }

    /** 默认黄色圆形底 + 人物图标占位 */
    private static void applyDefaultAvatar(Context context, ImageView imageView) {
        imageView.setImageDrawable(null);
        imageView.setImageTintList(null);
        imageView.setBackgroundResource(R.drawable.bg_avatar_placeholder);
        imageView.setImageResource(R.drawable.ic_person);
        imageView.setImageTintList(ColorStateList.valueOf(
                ContextCompat.getColor(context, R.color.color_on_primary)));
        imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);

        int padding = 0;
        ViewGroup.LayoutParams lp = imageView.getLayoutParams();
        if (lp != null && lp.width > 0) {
            padding = Math.round(lp.width * 0.24f);
        }
        if (padding <= 0) {
            padding = Math.round(18 * context.getResources().getDisplayMetrics().density);
        }
        imageView.setPadding(padding, padding, padding, padding);
    }
}
