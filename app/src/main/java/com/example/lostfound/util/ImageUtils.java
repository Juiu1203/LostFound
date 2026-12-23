package com.example.lostfound.util;

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.core.content.ContextCompat;

import com.example.lostfound.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * 物品照片工具类：
 * - 从系统图片选择器 Uri 读取并压缩保存到应用内部目录 getFilesDir()/item_photos/item_<timestamp>.jpg
 * - 列表/详情按目标尺寸采样解码，避免大图 OOM
 * - 无图或文件丢失时生成按类别区分的彩色占位图（矢量图标 + 浅色圆形/渐变底）
 * 全程不申请存储权限，不引入第三方图片库。
 */
public final class ImageUtils {

    public static final String ITEM_PHOTO_DIR = "item_photos";
    public static final String FILE_PREFIX = "item_";
    public static final String FILE_SUFFIX = ".jpg";

    /** 保存原图最长边上限 */
    private static final int MAX_PHOTO_SIZE = 1080;
    /** 列表缩略图目标尺寸 */
    private static final int THUMB_MAX_SIZE = 280;
    /** JPEG 压缩质量 */
    private static final int JPEG_QUALITY = 85;

    private ImageUtils() {
        // 工具类禁止实例化
    }

    /** 应用内部物品照片目录 */
    public static File getPhotoDir(Context context) {
        return new File(context.getFilesDir(), ITEM_PHOTO_DIR);
    }

    /**
     * 读取 Uri 并压缩保存为 item_<timestamp>.jpg，返回绝对路径；失败返回 null。
     * 应在后台线程调用（内部为同步 IO/解码）。
     */
    public static String savePhotoFromUri(Context context, Uri uri) {
        if (context == null || uri == null) {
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
            while (maxSide / (sampleSize * 2) >= MAX_PHOTO_SIZE) {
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

            // 第三步：最长边缩放到约 1080px 以内（小图不放大）
            Bitmap result = scaleDownIfNeeded(decoded, MAX_PHOTO_SIZE);

            File dir = getPhotoDir(context);
            if (!dir.exists() && !dir.mkdirs()) {
                result.recycle();
                return null;
            }
            // 文件名仅小写英文、数字、下划线
            String fileName = FILE_PREFIX + System.currentTimeMillis() + FILE_SUFFIX;
            File target = new File(dir, fileName);
            boolean compressed;
            try (FileOutputStream fos = new FileOutputStream(target)) {
                compressed = result.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos);
                fos.flush();
            }
            result.recycle();
            if (!compressed) {
                target.delete();
                return null;
            }
            return target.getAbsolutePath();
        } catch (Exception e) {
            return null;
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * 按目标尺寸采样并缩放加载图片，返回 Bitmap；文件不存在或解码失败返回 null。
     */
    public static Bitmap decodeSampled(String photoPath, int maxSide) {
        if (photoPath == null || photoPath.trim().isEmpty() || maxSide <= 0) {
            return null;
        }
        File file = new File(photoPath.trim());
        if (!file.exists() || !file.isFile()) {
            return null;
        }
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            int sampleSize = 1;
            while (maxDim / (sampleSize * 2) >= maxSide) {
                sampleSize *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sampleSize;
            Bitmap decoded = BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
            if (decoded == null) {
                return null;
            }
            return scaleDownIfNeeded(decoded, maxSide);
        } catch (Exception e) {
            return null;
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    /** 长边大于 maxSide 时按比例缩小，小图不放大 */
    private static Bitmap scaleDownIfNeeded(Bitmap source, int maxSide) {
        int width = source.getWidth();
        int height = source.getHeight();
        int maxDim = Math.max(width, height);
        if (maxDim <= maxSide) {
            return source;
        }
        float scale = (float) maxSide / maxDim;
        int newWidth = Math.max(1, Math.round(width * scale));
        int newHeight = Math.max(1, Math.round(height * scale));
        Bitmap scaled = Bitmap.createScaledBitmap(source, newWidth, newHeight, true);
        if (scaled != source) {
            source.recycle();
        }
        return scaled;
    }

    /** 列表卡片缩略图：约 280px，12dp 圆角；无图时显示圆形类别占位图 */
    public static void loadListThumbnail(Context context, ImageView imageView,
                                         String photoPath, String category) {
        loadPhotoInto(context, imageView, photoPath, category,
                THUMB_MAX_SIZE, 12, true);
    }

    /** 首页最新信息小缩略图：复用列表缩略图加载 */
    public static void loadMainThumbnail(Context context, ImageView imageView,
                                         String photoPath, String category) {
        loadPhotoInto(context, imageView, photoPath, category,
                200, 10, true);
    }

    /** 发布/编辑页预览：约 512px，12dp 圆角；无图时显示类别渐变占位图 */
    public static void loadEditPreview(Context context, ImageView imageView,
                                       String photoPath, String category) {
        loadPhotoInto(context, imageView, photoPath, category,
                512, 12, false);
    }

    /** 详情页大图：约 1080px，16dp 圆角；无图时显示类别主题渐变占位图 */
    public static void loadDetailPhoto(Context context, ImageView imageView,
                                       String photoPath, String category) {
        loadPhotoInto(context, imageView, photoPath, category,
                MAX_PHOTO_SIZE, 16, false);
    }

    /** 通用加载：优先本地照片，否则回退占位图 */
    private static void loadPhotoInto(Context context, ImageView imageView,
                                      String photoPath, String category,
                                      int maxSide, int cornerRadiusDp,
                                      boolean circlePlaceholder) {
        if (context == null || imageView == null) {
            return;
        }
        Bitmap bitmap = null;
        if (photoPath != null && !photoPath.trim().isEmpty()) {
            File file = new File(photoPath.trim());
            if (file.exists()) {
                bitmap = decodeSampled(file.getAbsolutePath(), maxSide);
            }
        }
        if (bitmap != null) {
            // 圆角裁切：背景设置透明圆角轮廓 + clipToOutline
            GradientDrawable clip = new GradientDrawable();
            clip.setColor(Color.TRANSPARENT);
            clip.setCornerRadius(dp2px(context, cornerRadiusDp));
            imageView.setBackground(clip);
            imageView.setClipToOutline(true);
            imageView.setPadding(0, 0, 0, 0);
            imageView.setImageTintList(null);
            imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            imageView.setImageBitmap(bitmap);
        } else if (circlePlaceholder) {
            applyCirclePlaceholder(context, imageView, category);
        } else {
            applyBannerPlaceholder(context, imageView, category, cornerRadiusDp);
        }
    }

    /** 类别浅色圆形底 + 类别矢量图标占位 */
    private static void applyCirclePlaceholder(Context context, ImageView imageView,
                                               String category) {
        int base = ContextCompat.getColor(context, categoryColorRes(category));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.argb(48, Color.red(base), Color.green(base), Color.blue(base)));

        imageView.setClipToOutline(false);
        imageView.setBackground(bg);
        imageView.setImageTintList(null);
        imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        imageView.setImageResource(categoryIconRes(category));
        imageView.setImageTintList(ColorStateList.valueOf(base));

        int size = 0;
        ViewGroup.LayoutParams lp = imageView.getLayoutParams();
        if (lp != null && lp.width > 0) {
            size = lp.width;
        }
        int padding = size > 0 ? Math.round(size * 0.24f) : dp2px(context, 18);
        imageView.setPadding(padding, padding, padding, padding);
    }

    /** 类别主题渐变大占位图（详情大图 / 编辑预览） */
    private static void applyBannerPlaceholder(Context context, ImageView imageView,
                                               String category, int cornerRadiusDp) {
        int base = ContextCompat.getColor(context, categoryColorRes(category));
        int light = blend(base, Color.WHITE, 0.22f);
        int dark = blend(base, Color.BLACK, 0.18f);
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{light, dark});
        bg.setCornerRadius(dp2px(context, cornerRadiusDp));

        imageView.setClipToOutline(false);
        imageView.setBackground(bg);
        imageView.setImageTintList(null);
        imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        imageView.setImageResource(categoryIconRes(category));
        imageView.setImageTintList(ColorStateList.valueOf(
                ContextCompat.getColor(context, R.color.color_on_primary)));

        int height = dp2px(context, 140);
        ViewGroup.LayoutParams lp = imageView.getLayoutParams();
        if (lp != null && lp.height > 0) {
            height = lp.height;
        }
        int padding = Math.max(dp2px(context, 16), Math.round(height * 0.26f));
        imageView.setPadding(padding, padding, padding, padding);
    }

    /** 删除本地物品照片：仅允许删除应用 item_photos 目录内的文件 */
    public static void deletePhotoFile(Context context, String photoPath) {
        if (context == null || photoPath == null || photoPath.trim().isEmpty()) {
            return;
        }
        try {
            File file = new File(photoPath.trim());
            if (!file.exists() || !isLocalPhotoFile(context, photoPath)) {
                return;
            }
            file.delete();
        } catch (Exception e) {
            // 删除失败不影响业务流程
        }
    }

    /** 判断路径是否位于应用专属 item_photos 目录内 */
    public static boolean isLocalPhotoFile(Context context, String photoPath) {
        if (context == null || photoPath == null || photoPath.trim().isEmpty()) {
            return false;
        }
        try {
            File dir = getPhotoDir(context);
            String dirPath = dir.getCanonicalPath() + File.separator;
            String filePath = new File(photoPath.trim()).getCanonicalPath();
            return filePath.startsWith(dirPath);
        } catch (Exception e) {
            return false;
        }
    }

    private static int categoryColorRes(String category) {
        if (category == null) {
            return R.color.color_tag_lost;
        }
        switch (category) {
            case "证件":
                return R.color.color_tag_found;
            case "电子产品":
                return R.color.color_primary;
            case "书籍":
                return R.color.color_coral;
            case "生活用品":
                return R.color.color_mint;
            default:
                return R.color.color_tag_lost;
        }
    }

    private static int categoryIconRes(String category) {
        if (category == null) {
            return R.drawable.ic_inbox;
        }
        switch (category) {
            case "证件":
                return R.drawable.ic_cat_card;
            case "电子产品":
                return R.drawable.ic_cat_electronics;
            case "书籍":
                return R.drawable.ic_cat_books;
            case "生活用品":
                return R.drawable.ic_cat_life;
            default:
                return R.drawable.ic_inbox;
        }
    }

    private static int blend(int base, int target, float ratio) {
        int r = Math.round(Color.red(base) * (1 - ratio) + Color.red(target) * ratio);
        int g = Math.round(Color.green(base) * (1 - ratio) + Color.green(target) * ratio);
        int b = Math.round(Color.blue(base) * (1 - ratio) + Color.blue(target) * ratio);
        return Color.rgb(r, g, b);
    }

    private static int dp2px(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}
