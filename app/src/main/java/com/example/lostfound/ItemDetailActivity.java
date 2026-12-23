package com.example.lostfound;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.lostfound.adapter.ItemAdapter;
import com.example.lostfound.dao.ItemDao;
import com.example.lostfound.dao.UserDao;
import com.example.lostfound.model.Item;
import com.example.lostfound.model.User;
import com.example.lostfound.util.Constants;
import com.example.lostfound.util.ImageUtils;
import com.example.lostfound.util.SpUtils;

import java.io.File;

/**
 * 信息详情页：展示完整信息，支持联系TA、标记已找回/已招领、编辑、删除。
 */
public class ItemDetailActivity extends AppCompatActivity {

    private ItemDao itemDao;
    private UserDao userDao;
    private SpUtils spUtils;

    private long itemId;
    private Item item;

    private LinearLayout llContent;
    private LinearLayout llEmpty;
    private ImageView ivDetailPhoto;
    private TextView tvEmoji;
    private TextView tvTypeTag;
    private TextView tvStatusTag;
    private TextView tvTitle;
    private TextView tvDescription;
    private TextView tvLocation;
    private TextView tvPublishTime;
    private TextView tvContact;
    private TextView tvPublisher;
    private com.google.android.material.button.MaterialButton btnContact;
    private com.google.android.material.button.MaterialButton btnResolve;
    private com.google.android.material.button.MaterialButton btnEdit;
    private com.google.android.material.button.MaterialButton btnDelete;
    private View btnBack;
    private View btnEmptyBack;
    private LinearLayout rowOwnerActions;
    private TextView tvOwnerHint;

    /** 编辑页返回 RESULT_OK 时重新加载信息 */
    private final ActivityResultLauncher<Intent> editLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    reloadItem();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_item_detail);

        itemDao = new ItemDao(this);
        userDao = new UserDao(this);
        spUtils = new SpUtils(this);

        initViews();
        applyWindowInsets();
        bindClick();

        itemId = getIntent().getLongExtra(Constants.EXTRA_ITEM_ID, -1);
        if (itemId <= 0) {
            showEmpty();
            return;
        }
        item = itemDao.queryById(itemId);
        if (item == null) {
            showEmpty();
            return;
        }
        // 记录最近浏览，供首页「最近浏览」展示
        spUtils.addRecentViewed(itemId);
        bindItem();
    }

    private void initViews() {
        llContent = findViewById(R.id.ll_content);
        llEmpty = findViewById(R.id.ll_empty);
        ivDetailPhoto = findViewById(R.id.iv_detail_photo);
        tvEmoji = findViewById(R.id.tv_emoji);
        tvTypeTag = findViewById(R.id.tv_type_tag);
        tvStatusTag = findViewById(R.id.tv_status_tag);
        tvTitle = findViewById(R.id.tv_title);
        tvDescription = findViewById(R.id.tv_description);
        tvLocation = findViewById(R.id.tv_location);
        tvPublishTime = findViewById(R.id.tv_publish_time);
        tvContact = findViewById(R.id.tv_contact);
        tvPublisher = findViewById(R.id.tv_publisher);
        btnContact = findViewById(R.id.btn_contact);
        btnResolve = findViewById(R.id.btn_resolve);
        btnEdit = findViewById(R.id.btn_edit);
        btnDelete = findViewById(R.id.btn_delete);
        btnBack = findViewById(R.id.btn_back);
        btnEmptyBack = findViewById(R.id.btn_empty_back);
        rowOwnerActions = findViewById(R.id.row_owner_actions);
        tvOwnerHint = findViewById(R.id.tv_owner_hint);
    }

    /** 用 WindowInsets 处理状态栏与手势导航条遮挡 */
    private void applyWindowInsets() {
        View root = findViewById(R.id.detail_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }

    private void bindClick() {
        btnBack.setOnClickListener(v -> finish());
        btnEmptyBack.setOnClickListener(v -> finish());
        ivDetailPhoto.setOnClickListener(v -> showPhotoPreview());
        btnContact.setOnClickListener(v -> showContactDialog());
        btnResolve.setOnClickListener(v -> markResolved());
        btnEdit.setOnClickListener(v -> openEdit());
        btnDelete.setOnClickListener(v -> confirmDelete());
    }

    /** 显示空状态：信息不存在或已被删除 */
    private void showEmpty() {
        llContent.setVisibility(View.GONE);
        llEmpty.setVisibility(View.VISIBLE);
    }

    private void reloadItem() {
        Item latest = itemDao.queryById(itemId);
        if (latest == null) {
            item = null;
            showEmpty();
            return;
        }
        item = latest;
        bindItem();
    }

    /** 绑定详情数据与标签样式 */
    private void bindItem() {
        llContent.setVisibility(View.VISIBLE);
        llEmpty.setVisibility(View.GONE);

        // 顶部大图：有本地照片显示照片，否则显示类别主题渐变占位图
        ImageUtils.loadDetailPhoto(this, ivDetailPhoto,
                item.getPhotoPath(), item.getCategory());

        // 类别 emoji
        tvEmoji.setText(ItemAdapter.categoryEmoji(item.getCategory()));
        tvTitle.setText(item.getTitle());

        // 类型标签：寻物 #FFB300 / 招领 #4DB6AC
        boolean isFound = Constants.TYPE_FOUND.equals(item.getType());
        tvTypeTag.setText(isFound ? R.string.type_found : R.string.type_lost);
        tvTypeTag.setBackgroundResource(
                isFound ? R.drawable.bg_tag_found : R.drawable.bg_tag_lost);

        // 状态标签：待认领（主色）/ 已找回 #9E9E9E
        boolean resolved = Constants.STATUS_RESOLVED.equals(item.getStatus());
        tvStatusTag.setText(resolved ? R.string.status_resolved : R.string.status_pending);
        tvStatusTag.setBackgroundResource(
                resolved ? R.drawable.bg_tag_resolved : R.drawable.bg_tag_pending);

        // 权限：所有用户可查看详情与联系TA；仅发布者显示编辑/删除/状态切换按钮
        boolean isOwner = spUtils.isCurrentUserItem(item);
        btnResolve.setVisibility(isOwner ? View.VISIBLE : View.GONE);
        rowOwnerActions.setVisibility(isOwner ? View.VISIBLE : View.GONE);
        tvOwnerHint.setVisibility(isOwner ? View.GONE : View.VISIBLE);

        // 发布者昵称：本人显示“我发布的”，非本人显示实际发布者
        String publisherName = resolvePublisherName(item);
        if (!isOwner) {
            tvOwnerHint.setText(getString(R.string.detail_owner_only_hint_format, publisherName));
        }

        // 标记按钮文案与可用状态（仅发布者可见）
        if (resolved) {
            btnResolve.setText(isFound ? R.string.detail_resolved_found : R.string.detail_resolved_lost);
            btnResolve.setEnabled(false);
            btnResolve.setAlpha(0.6f);
        } else {
            btnResolve.setText(isFound
                    ? R.string.detail_mark_found_resolved : R.string.detail_mark_lost_resolved);
            btnResolve.setEnabled(true);
            btnResolve.setAlpha(1f);
        }

        // 描述
        String desc = item.getDescription();
        if (desc == null || desc.trim().isEmpty()) {
            tvDescription.setText(R.string.list_description_empty);
        } else {
            tvDescription.setText(desc);
        }

        // 地点
        String location = item.getLocation();
        if (location == null || location.trim().isEmpty()) {
            location = getString(R.string.list_location_empty);
        }
        tvLocation.setText(location);

        // 发布时间
        String time = item.getPublishTime();
        if (time == null || time.trim().isEmpty()) {
            time = getString(R.string.list_location_empty);
        }
        tvPublishTime.setText(time);

        // 联系方式
        String contact = item.getContact();
        if (contact == null || contact.trim().isEmpty()) {
            contact = getString(R.string.list_contact_empty);
        }
        tvContact.setText(contact);

        // 发布者展示：本人显示“我发布的”标签，非本人显示昵称
        if (isOwner) {
            tvPublisher.setText(R.string.publisher_mine);
            tvPublisher.setTextColor(ContextCompat.getColor(this, R.color.color_tag_found));
        } else {
            tvPublisher.setText(publisherName);
            tvPublisher.setTextColor(ContextCompat.getColor(this, R.color.color_text_primary));
        }
    }

    /** 解析发布者昵称，用于详情展示与权限提示 */
    private String resolvePublisherName(Item item) {
        User publisher = userDao.getUserById(item.getUserId());
        if (publisher != null && publisher.getNickname() != null
                && !publisher.getNickname().trim().isEmpty()) {
            return publisher.getNickname();
        }
        return getString(R.string.detail_publisher_unknown);
    }

    /** 点击大图：黑色全屏 Dialog 预览（按较大尺寸采样，点击任意处关闭） */
    private void showPhotoPreview() {
        if (item == null) {
            return;
        }
        String photoPath = item.getPhotoPath();
        if (photoPath == null || photoPath.trim().isEmpty()
                || !new File(photoPath.trim()).exists()) {
            Toast.makeText(this, R.string.detail_no_photo_preview, Toast.LENGTH_SHORT).show();
            return;
        }
        Bitmap bitmap = ImageUtils.decodeSampled(photoPath.trim(), 1440);
        if (bitmap == null) {
            Toast.makeText(this, R.string.detail_no_photo_preview, Toast.LENGTH_SHORT).show();
            return;
        }
        ImageView preview = new ImageView(this);
        preview.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackgroundColor(Color.BLACK);
        preview.setImageBitmap(bitmap);

        final Dialog dialog = new Dialog(this,
                android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog.setContentView(preview);
        preview.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    /** 联系TA：弹窗显示联系方式 */
    private void showContactDialog() {
        if (item == null) {
            return;
        }
        String contact = item.getContact();
        if (contact == null || contact.trim().isEmpty()) {
            contact = getString(R.string.list_contact_empty);
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.detail_btn_contact)
                .setMessage(getString(R.string.detail_contact_message, contact))
                .setPositiveButton(R.string.detail_contact_ok, null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(ContextCompat.getColor(this, R.color.color_coral));
    }

    /** 标记已找回 / 已招领：仅发布者可操作，更新状态并广播刷新 */
    private void markResolved() {
        if (item == null || !spUtils.isCurrentUserItem(item)
                || Constants.STATUS_RESOLVED.equals(item.getStatus())) {
            return;
        }
        item.setStatus(Constants.STATUS_RESOLVED);
        int rows = itemDao.updateItem(item);
        if (rows > 0) {
            sendDataChanged();
            bindItem();
            boolean isFound = Constants.TYPE_FOUND.equals(item.getType());
            Toast.makeText(this,
                    isFound ? R.string.detail_marked_found : R.string.detail_marked_lost,
                    Toast.LENGTH_SHORT).show();
        }
    }

    /** 编辑：仅发布者可操作，带 EXTRA_ITEM_ID 跳转编辑页，返回 RESULT_OK 时刷新 */
    private void openEdit() {
        if (item == null || !spUtils.isCurrentUserItem(item)) {
            return;
        }
        Intent intent = new Intent(this, EditItemActivity.class);
        intent.putExtra(Constants.EXTRA_ITEM_ID, item.getId());
        editLauncher.launch(intent);
    }

    /** 删除确认：仅发布者可操作，确认后删除、发送广播并返回列表 */
    private void confirmDelete() {
        if (item == null || !spUtils.isCurrentUserItem(item)) {
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setMessage(R.string.delete_confirm_message)
                .setNegativeButton(R.string.delete_confirm_cancel, null)
                .setPositiveButton(R.string.delete_confirm_ok, (d, which) -> {
                    itemDao.deleteItem(item.getId());
                    sendDataChanged();
                    Toast.makeText(this, R.string.delete_success, Toast.LENGTH_SHORT).show();
                    finish();
                })
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(ContextCompat.getColor(this, R.color.color_coral));
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                .setTextColor(ContextCompat.getColor(this, R.color.color_text_secondary));
    }

    /** 发送数据变更广播（仅本应用接收） */
    private void sendDataChanged() {
        Intent intent = new Intent(Constants.ACTION_DATA_CHANGED);
        intent.setPackage(getPackageName());
        sendBroadcast(intent);
    }
}
