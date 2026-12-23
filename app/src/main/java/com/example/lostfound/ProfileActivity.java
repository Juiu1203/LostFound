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

import com.example.lostfound.dao.UserDao;
import com.example.lostfound.model.User;
import com.example.lostfound.util.AvatarUtils;
import com.example.lostfound.util.Constants;
import com.example.lostfound.util.SpUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.io.File;

/**
 * 个人资料页：本地头像选择（系统图片选择器，无需存储权限）、昵称/联系方式编辑。
 * 保存后写入 SpUtils 并同步更新 user 表当前用户（userId 不变），未保存返回不修改数据。
 */
public class ProfileActivity extends AppCompatActivity {

    private SpUtils spUtils;
    private UserDao userDao;

    private ImageView ivAvatar;
    private TextView tvChangeAvatar;
    private TextInputLayout tilNickname;
    private TextInputLayout tilContact;
    private TextInputEditText etNickname;
    private TextInputEditText etContact;
    private MaterialButton btnSave;

    /** 已压缩但尚未提交的临时头像路径 */
    private String pendingAvatarPath;

    /** 系统图片选择器：只选择图片，不申请任何存储权限 */
    private final ActivityResultLauncher<String> avatarPicker =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    onAvatarPicked(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_profile);

        spUtils = new SpUtils(this);
        userDao = new UserDao(this);

        initViews();
        applyWindowInsets();
        bindClick();
        loadProfile();
    }

    private void initViews() {
        ivAvatar = findViewById(R.id.iv_profile_avatar);
        tvChangeAvatar = findViewById(R.id.tv_change_avatar);
        tilNickname = findViewById(R.id.til_nickname);
        tilContact = findViewById(R.id.til_contact);
        etNickname = findViewById(R.id.et_nickname);
        etContact = findViewById(R.id.et_contact);
        btnSave = findViewById(R.id.btn_save_profile);
    }

    /** 用 WindowInsets 处理状态栏与手势导航条遮挡 */
    private void applyWindowInsets() {
        View root = findViewById(R.id.profile_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }

    private void bindClick() {
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        View.OnClickListener pickAvatarListener = v -> avatarPicker.launch("image/*");
        ivAvatar.setOnClickListener(pickAvatarListener);
        tvChangeAvatar.setOnClickListener(pickAvatarListener);
        btnSave.setOnClickListener(v -> saveProfile());
    }

    /** 回填当前昵称、联系方式与头像 */
    private void loadProfile() {
        etNickname.setText(spUtils.getNickname());

        String contact = spUtils.getContact();
        if (contact == null || contact.trim().isEmpty()) {
            // 兼容首次使用：SpUtils 未保存时回退读取当前用户资料
            User currentUser = userDao.getUserById(spUtils.getCurrentUserId());
            if (currentUser != null && currentUser.getContact() != null) {
                contact = currentUser.getContact();
            }
        }
        etContact.setText(contact == null ? "" : contact);

        AvatarUtils.loadAvatar(this, ivAvatar);
    }

    /** 选中图片后压缩保存为临时头像并预览（点击保存才正式提交） */
    private void onAvatarPicked(Uri uri) {
        String path = AvatarUtils.savePendingAvatarFromUri(this, uri);
        if (path == null) {
            Toast.makeText(this, R.string.profile_avatar_error, Toast.LENGTH_SHORT).show();
            return;
        }
        if (pendingAvatarPath != null && !pendingAvatarPath.equals(path)) {
            AvatarUtils.discardPendingAvatar(pendingAvatarPath);
        }
        pendingAvatarPath = path;
        if (!AvatarUtils.loadAvatarFile(this, ivAvatar, new File(path))) {
            AvatarUtils.discardPendingAvatar(path);
            pendingAvatarPath = null;
            AvatarUtils.loadAvatar(this, ivAvatar);
            Toast.makeText(this, R.string.profile_avatar_error, Toast.LENGTH_SHORT).show();
        }
    }

    /** 校验并保存：昵称/联系方式必填，联系方式为 5-20 位数字 */
    private void saveProfile() {
        String nickname = etNickname.getText().toString().trim();
        String contact = etContact.getText().toString().trim();

        if (nickname.isEmpty()) {
            tilNickname.setError(getString(R.string.settings_error_nickname));
            return;
        }
        boolean valid = true;
        if (nickname.length() > 20) {
            tilNickname.setError(getString(R.string.profile_nickname_too_long));
            valid = false;
        } else {
            tilNickname.setError(null);
        }
        if (contact.isEmpty()) {
            tilContact.setError(getString(R.string.error_contact_required));
            valid = false;
        } else if (!contact.matches("\\d{5,20}")) {
            tilContact.setError(getString(R.string.profile_contact_invalid));
            valid = false;
        } else {
            tilContact.setError(null);
        }
        if (!valid) {
            return;
        }

        // 如有新头像，先提交临时文件为正式头像 avatar.jpg
        String newAvatarPath = null;
        if (pendingAvatarPath != null) {
            newAvatarPath = AvatarUtils.commitPendingAvatar(this, pendingAvatarPath);
            if (newAvatarPath == null) {
                Toast.makeText(this, R.string.profile_avatar_error, Toast.LENGTH_SHORT).show();
                return;
            }
        }

        spUtils.setNickname(nickname);
        spUtils.setContact(contact);
        if (newAvatarPath != null) {
            spUtils.setAvatarPath(newAvatarPath);
            pendingAvatarPath = null;
        }

        // 同步更新 user 表当前用户资料，userId 保持默认 1 不变
        long currentUserId = spUtils.getCurrentUserId();
        User currentUser = userDao.getUserById(currentUserId);
        if (currentUser != null) {
            currentUser.setNickname(nickname);
            currentUser.setContact(contact);
            userDao.updateUser(currentUser);
        }

        Intent changed = new Intent(Constants.ACTION_DATA_CHANGED);
        changed.setPackage(getPackageName());
        sendBroadcast(changed);

        Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show();
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // 未保存直接返回时清理临时头像，不覆盖原头像
        if (pendingAvatarPath != null) {
            AvatarUtils.discardPendingAvatar(pendingAvatarPath);
            pendingAvatarPath = null;
        }
    }
}
