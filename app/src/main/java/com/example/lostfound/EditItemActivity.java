package com.example.lostfound;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.lostfound.dao.ItemDao;
import com.example.lostfound.model.Item;
import com.example.lostfound.util.Constants;
import com.example.lostfound.util.ImageUtils;
import com.example.lostfound.util.SpUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 新增 / 编辑信息页：
 * 无 EXTRA_ITEM_ID 为新增，有 EXTRA_ITEM_ID 为编辑并回填数据。
 */
public class EditItemActivity extends AppCompatActivity {

    private static final int MAX_TITLE_LENGTH = 30;
    private static final int MIN_TITLE_LENGTH = 2;

    private ItemDao itemDao;
    private SpUtils spUtils;

    private TextView tvEditTitle;
    private TextView tvTypeLockHint;
    private TextView[] typeChips;
    private TextView[] categoryChips;
    private TextView[] statusChips;
    private TextInputLayout tilTitle;
    private TextInputLayout tilDescription;
    private TextInputLayout tilLocation;
    private TextInputLayout tilContact;
    private TextInputEditText etTitle;
    private TextInputEditText etDescription;
    private TextInputEditText etLocation;
    private TextInputEditText etContact;
    private MaterialButton btnCancel;
    private MaterialButton btnSave;
    private View llPhotoAdd;
    private View llPhotoPreview;
    private ImageView ivPhotoPreview;
    private MaterialButton btnChangePhoto;
    private MaterialButton btnRemovePhoto;

    // 当前表单照片路径：空字符串表示无照片
    private String currentPhotoPath = "";
    // 进入编辑时的原始照片路径，用于取消/更换时清理文件
    private String originalPhotoPath = "";
    private boolean photoSaved = false;
    private final ExecutorService photoExecutor = Executors.newSingleThreadExecutor();

    /** 系统图片选择器：只选图片，不申请存储权限 */
    private final ActivityResultLauncher<String> photoPicker =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    pickPhoto(uri);
                }
            });

    // -1 表示新增模式
    private long itemId = -1;
    private Item existingItem;

    private String selectedType = Constants.TYPE_LOST;
    private String selectedCategory = Constants.CATEGORIES[0];
    private String selectedStatus = Constants.STATUS_PENDING;

    // 类型锁定：首页寻物/招领入口或编辑模式进入时锁定，不能切换类型
    private boolean typeLocked = false;
    private String lockedType;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_edit_item);

        itemDao = new ItemDao(this);
        spUtils = new SpUtils(this);

        initViews();
        applyWindowInsets();
        setupChips();
        bindClick();
        initMode();
    }

    private void initViews() {
        tvEditTitle = findViewById(R.id.tv_edit_title);
        tvTypeLockHint = findViewById(R.id.tv_type_lock_hint);
        tilTitle = findViewById(R.id.til_title);
        tilDescription = findViewById(R.id.til_description);
        tilLocation = findViewById(R.id.til_location);
        tilContact = findViewById(R.id.til_contact);
        etTitle = findViewById(R.id.et_title);
        etDescription = findViewById(R.id.et_description);
        etLocation = findViewById(R.id.et_location);
        etContact = findViewById(R.id.et_contact);
        btnCancel = findViewById(R.id.btn_cancel);
        btnSave = findViewById(R.id.btn_save);
        llPhotoAdd = findViewById(R.id.ll_photo_add);
        llPhotoPreview = findViewById(R.id.ll_photo_preview);
        ivPhotoPreview = findViewById(R.id.iv_photo_preview);
        btnChangePhoto = findViewById(R.id.btn_change_photo);
        btnRemovePhoto = findViewById(R.id.btn_remove_photo);
    }

    /** 用 WindowInsets 处理状态栏与手势导航条遮挡 */
    private void applyWindowInsets() {
        View root = findViewById(R.id.edit_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }

    private void setupChips() {
        typeChips = new TextView[]{
                findViewById(R.id.chip_type_lost),
                findViewById(R.id.chip_type_found)
        };
        for (int i = 0; i < typeChips.length; i++) {
            final int index = i;
            typeChips[i].setOnClickListener(v -> {
                // 类型锁定时不可切换
                if (!typeLocked) {
                    applyTypeFilter(index);
                }
            });
        }

        categoryChips = new TextView[]{
                findViewById(R.id.chip_category_id),
                findViewById(R.id.chip_category_electronics),
                findViewById(R.id.chip_category_books),
                findViewById(R.id.chip_category_life),
                findViewById(R.id.chip_category_other)
        };
        for (int i = 0; i < categoryChips.length; i++) {
            final int index = i;
            categoryChips[i].setOnClickListener(v -> applyCategoryFilter(index));
        }

        statusChips = new TextView[]{
                findViewById(R.id.chip_status_pending),
                findViewById(R.id.chip_status_resolved)
        };
        for (int i = 0; i < statusChips.length; i++) {
            final int index = i;
            statusChips[i].setOnClickListener(v -> applyStatusFilter(index));
        }
    }

    private void bindClick() {
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        btnCancel.setOnClickListener(v -> finish());
        btnSave.setOnClickListener(v -> save());
        View.OnClickListener pickListener = v -> photoPicker.launch("image/*");
        llPhotoAdd.setOnClickListener(pickListener);
        btnChangePhoto.setOnClickListener(pickListener);
        btnRemovePhoto.setOnClickListener(v -> removePhoto());
    }

    /** 根据是否携带 EXTRA_ITEM_ID 进入新增或编辑模式 */
    private void initMode() {
        itemId = getIntent().getLongExtra(Constants.EXTRA_ITEM_ID, -1);
        if (itemId > 0) {
            existingItem = itemDao.queryById(itemId);
            if (existingItem == null) {
                Toast.makeText(this, R.string.edit_item_not_found, Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            // 编辑：仅发布者可编辑，非本人直接拒绝
            if (!spUtils.isCurrentUserItem(existingItem)) {
                Toast.makeText(this, R.string.edit_not_owner, Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            tvEditTitle.setText(R.string.edit_title_edit);
            // 编辑模式：类型锁定为原信息类型，不允许寻物/招领互改
            lockedType = Constants.TYPE_FOUND.equals(existingItem.getType())
                    ? Constants.TYPE_FOUND : Constants.TYPE_LOST;
            typeLocked = true;
            // 回显原有照片，允许更换或移除
            originalPhotoPath = existingItem.getPhotoPath() == null
                    ? "" : existingItem.getPhotoPath().trim();
            currentPhotoPath = originalPhotoPath;
            fillForm(existingItem);
            applyTypeLock();
        } else {
            existingItem = null;
            tvEditTitle.setText(R.string.edit_title_add);

            String presetType = getIntent().getStringExtra(Constants.EXTRA_PRESET_TYPE);
            boolean lockRequested = getIntent().getBooleanExtra(
                    Constants.EXTRA_TYPE_LOCKED, false);
            boolean hasValidPreset = Constants.TYPE_LOST.equals(presetType)
                    || Constants.TYPE_FOUND.equals(presetType);

            String initialType;
            if (lockRequested && hasValidPreset) {
                // 首页「寻物 / 招领」入口：锁定入口指定类型
                typeLocked = true;
                lockedType = presetType;
                initialType = lockedType;
            } else {
                // 通用发布入口：优先入口预选，其次设置中的默认类型，允许自由切换
                typeLocked = false;
                lockedType = null;
                initialType = hasValidPreset ? presetType : spUtils.getDefaultType();
            }

            applyTypeFilter(Constants.TYPE_FOUND.equals(initialType) ? 1 : 0);
            if (typeLocked) {
                applyTypeLock();
            }
            applyCategoryFilter(0);
            applyStatusFilter(0);
            originalPhotoPath = "";
            currentPhotoPath = "";
            updatePhotoPreview();
            // 联系方式默认读取 SpUtils 中保存的 contact
            etContact.setText(spUtils.getContact());
        }
    }

    /** 刷新照片预览：无照片显示“＋ 添加照片”，有照片显示缩略图与更换/移除按钮 */
    private void updatePhotoPreview() {
        if (llPhotoAdd == null || llPhotoPreview == null) {
            return;
        }
        boolean hasPhoto = currentPhotoPath != null && !currentPhotoPath.trim().isEmpty();
        llPhotoAdd.setVisibility(hasPhoto ? View.GONE : View.VISIBLE);
        llPhotoPreview.setVisibility(hasPhoto ? View.VISIBLE : View.GONE);
        if (hasPhoto) {
            ImageUtils.loadEditPreview(this, ivPhotoPreview, currentPhotoPath, selectedCategory);
        }
    }

    /** 选中图片后在后台线程压缩保存，完成后在主线程刷新预览 */
    private void pickPhoto(Uri uri) {
        Toast.makeText(this, R.string.edit_photo_processing, Toast.LENGTH_SHORT).show();
        photoExecutor.execute(() -> {
            String path = ImageUtils.savePhotoFromUri(getApplicationContext(), uri);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    if (path != null) {
                        ImageUtils.deletePhotoFile(getApplicationContext(), path);
                    }
                    return;
                }
                if (path == null) {
                    Toast.makeText(this, R.string.edit_photo_failed, Toast.LENGTH_SHORT).show();
                    return;
                }
                // 清理上一次尚未保存的新换图文件，不动原记录照片文件
                if (currentPhotoPath != null && !currentPhotoPath.isEmpty()
                        && !currentPhotoPath.equals(originalPhotoPath)
                        && !currentPhotoPath.equals(path)) {
                    ImageUtils.deletePhotoFile(getApplicationContext(), currentPhotoPath);
                }
                currentPhotoPath = path;
                updatePhotoPreview();
            });
        });
    }

    /** 移除照片：仅置空当前 photoPath 与预览，保存时再写库并清理原文件 */
    private void removePhoto() {
        if (currentPhotoPath != null && !currentPhotoPath.isEmpty()
                && !currentPhotoPath.equals(originalPhotoPath)) {
            ImageUtils.deletePhotoFile(getApplicationContext(), currentPhotoPath);
        }
        currentPhotoPath = "";
        updatePhotoPreview();
    }

    /** 保存成功后标记并清理被替换/移除的旧照片文件 */
    private void onPhotoSaved() {
        photoSaved = true;
        if (!originalPhotoPath.isEmpty() && !originalPhotoPath.equals(currentPhotoPath)) {
            ImageUtils.deletePhotoFile(getApplicationContext(), originalPhotoPath);
        }
    }

    /** 编辑模式回填已有数据 */
    private void fillForm(Item item) {
        applyTypeFilter(Constants.TYPE_FOUND.equals(item.getType()) ? 1 : 0);
        applyCategoryFilter(categoryIndex(item.getCategory()));
        applyStatusFilter(Constants.STATUS_RESOLVED.equals(item.getStatus()) ? 1 : 0);

        etTitle.setText(item.getTitle());
        etDescription.setText(item.getDescription());
        etLocation.setText(item.getLocation());
        etContact.setText(item.getContact());
    }

    private int categoryIndex(String category) {
        for (int i = 0; i < Constants.CATEGORIES.length; i++) {
            if (Constants.CATEGORIES[i].equals(category)) {
                return i;
            }
        }
        return Constants.CATEGORIES.length - 1;
    }

    private void applyTypeFilter(int index) {
        if (typeLocked && lockedType != null) {
            // 类型已锁定：任何切换都强制回到锁定类型
            index = Constants.TYPE_FOUND.equals(lockedType) ? 1 : 0;
        }
        for (int i = 0; i < typeChips.length; i++) {
            typeChips[i].setSelected(i == index);
        }
        selectedType = index == 1 ? Constants.TYPE_FOUND : Constants.TYPE_LOST;
        updateStatusChipLabels();
    }

    /** 状态选项按类型显示对应文案（数据库值仍为 pending / resolved） */
    private void updateStatusChipLabels() {
        statusChips[0].setText(R.string.status_pending);
        statusChips[1].setText(Constants.TYPE_FOUND.equals(selectedType)
                ? R.string.status_found_resolved : R.string.status_resolved);
    }

    /** 锁定类型：隐藏另一个类型按钮、显示锁定提示，并强制选中锁定类型 */
    private void applyTypeLock() {
        if (!typeLocked || lockedType == null) {
            return;
        }
        boolean isFound = Constants.TYPE_FOUND.equals(lockedType);
        int visibleIndex = isFound ? 1 : 0;
        int hiddenIndex = isFound ? 0 : 1;

        typeChips[hiddenIndex].setVisibility(View.GONE);
        typeChips[visibleIndex].setVisibility(View.VISIBLE);
        applyTypeFilter(visibleIndex);

        tvTypeLockHint.setVisibility(View.VISIBLE);
        tvTypeLockHint.setText(isFound
                ? R.string.edit_type_lock_found : R.string.edit_type_lock_lost);
    }

    private void applyCategoryFilter(int index) {
        for (int i = 0; i < categoryChips.length; i++) {
            categoryChips[i].setSelected(i == index);
        }
        if (index >= 0 && index < Constants.CATEGORIES.length) {
            selectedCategory = Constants.CATEGORIES[index];
        } else {
            selectedCategory = Constants.CATEGORIES[0];
        }
        // 没有真实照片文件时，类别切换同步刷新占位图
        boolean hasRealPhoto = currentPhotoPath != null && !currentPhotoPath.trim().isEmpty()
                && new File(currentPhotoPath).exists();
        if (!hasRealPhoto) {
            updatePhotoPreview();
        }
    }

    private void applyStatusFilter(int index) {
        for (int i = 0; i < statusChips.length; i++) {
            statusChips[i].setSelected(i == index);
        }
        selectedStatus = index == 1 ? Constants.STATUS_RESOLVED : Constants.STATUS_PENDING;
    }

    /** 表单校验：必填项与标题长度，失败时用 TextInputLayout 提示并拦截保存 */
    private boolean validate() {
        boolean valid = true;

        String title = etTitle.getText().toString().trim();
        if (title.isEmpty()) {
            tilTitle.setError(getString(R.string.error_title_required));
            valid = false;
        } else if (title.length() < MIN_TITLE_LENGTH) {
            tilTitle.setError(getString(R.string.error_title_too_short));
            valid = false;
        } else if (title.length() > MAX_TITLE_LENGTH) {
            tilTitle.setError(getString(R.string.error_title_too_long));
            valid = false;
        } else {
            tilTitle.setError(null);
        }

        String description = etDescription.getText().toString().trim();
        if (description.isEmpty()) {
            tilDescription.setError(getString(R.string.error_description_required));
            valid = false;
        } else {
            tilDescription.setError(null);
        }

        String location = etLocation.getText().toString().trim();
        if (location.isEmpty()) {
            tilLocation.setError(getString(R.string.error_location_required));
            valid = false;
        } else {
            tilLocation.setError(null);
        }

        String contact = etContact.getText().toString().trim();
        if (contact.isEmpty()) {
            tilContact.setError(getString(R.string.error_contact_required));
            valid = false;
        } else {
            tilContact.setError(null);
        }

        return valid;
    }

    /** 保存：新增走 insertItem，编辑走 updateItem，成功后广播并回传 EXTRA_ITEM_ID */
    private void save() {
        if (!validate()) {
            return;
        }
        String title = etTitle.getText().toString().trim();
        String description = etDescription.getText().toString().trim();
        String location = etLocation.getText().toString().trim();
        String contact = etContact.getText().toString().trim();

        boolean isEdit = existingItem != null;
        Item item = isEdit ? existingItem : new Item();
        // 类型锁定时强制使用锁定值，不能被其他逻辑覆盖
        String saveType = (typeLocked && lockedType != null) ? lockedType : selectedType;
        item.setType(saveType);
        item.setCategory(selectedCategory);
        item.setTitle(title);
        item.setDescription(description);
        item.setLocation(location);
        item.setContact(contact);
        item.setStatus(selectedStatus);
        // 写入最终照片路径（无照片为空字符串）
        item.setPhotoPath(currentPhotoPath == null ? "" : currentPhotoPath.trim());

        if (isEdit) {
            String publishTime = item.getPublishTime();
            if (publishTime == null || publishTime.trim().isEmpty()) {
                item.setPublishTime(currentTime());
            }
            int rows = itemDao.updateItem(item);
            if (rows > 0) {
                syncDefaultsToSp(contact, true);
                onPhotoSaved();
                sendDataChanged();
                Toast.makeText(this, R.string.edit_save_success, Toast.LENGTH_SHORT).show();
                Intent result = new Intent();
                result.putExtra(Constants.EXTRA_ITEM_ID, item.getId());
                setResult(RESULT_OK, result);
                finish();
            } else {
                Toast.makeText(this, R.string.edit_save_failed, Toast.LENGTH_SHORT).show();
            }
        } else {
            item.setPublishTime(currentTime());
            // 强制写入当前用户 id（默认 1），保证本人可编辑
            item.setUserId(spUtils.getCurrentUserId());
            long newId = itemDao.insertItem(item);
            if (newId > 0) {
                item.setId(newId);
                syncDefaultsToSp(contact, false);
                onPhotoSaved();
                sendDataChanged();
                Toast.makeText(this, R.string.edit_add_success, Toast.LENGTH_SHORT).show();
                Intent result = new Intent();
                result.putExtra(Constants.EXTRA_ITEM_ID, newId);
                setResult(RESULT_OK, result);
                finish();
            } else {
                Toast.makeText(this, R.string.edit_save_failed, Toast.LENGTH_SHORT).show();
            }
        }
    }

    /**
     * 保存成功后回写默认值：联系方式变化时写入默认联系方式；
     * 新增时同步当前类型为默认发布类型（沿用 SpUtils 现有接口与 key）。
     */
    private void syncDefaultsToSp(String contact, boolean isEdit) {
        if (!contact.equals(spUtils.getContact())) {
            spUtils.setContact(contact);
        }
        if (!isEdit) {
            spUtils.setDefaultType(selectedType);
        }
    }

    private String currentTime() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(new Date());
    }

    /** 发送数据变更广播（仅本应用接收） */
    private void sendDataChanged() {
        Intent intent = new Intent(Constants.ACTION_DATA_CHANGED);
        intent.setPackage(getPackageName());
        sendBroadcast(intent);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        photoExecutor.shutdownNow();
        // 未保存直接返回时清理本次新选但未入库的照片文件
        if (!photoSaved && currentPhotoPath != null && !currentPhotoPath.isEmpty()
                && !currentPhotoPath.equals(originalPhotoPath)) {
            ImageUtils.deletePhotoFile(getApplicationContext(), currentPhotoPath);
        }
    }
}
