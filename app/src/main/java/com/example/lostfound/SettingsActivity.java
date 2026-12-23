package com.example.lostfound;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.lostfound.util.AvatarUtils;
import com.example.lostfound.util.BackupManager;
import com.example.lostfound.util.Constants;
import com.example.lostfound.util.SpUtils;
import com.google.android.material.button.MaterialButton;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 设置页：个人资料卡片（跳转 ProfileActivity）、外观（主题模式）、
 * 偏好（默认发布类型 / 最近浏览）、数据备份、关于版权。
 * 所有设置统一通过 SpUtils 持久化。
 */
public class SettingsActivity extends AppCompatActivity {

    private SpUtils spUtils;
    private BackupManager backupManager;

    private ImageView ivSettingsAvatar;
    private TextView tvSettingsNickname;
    private TextView tvSettingsContact;
    private TextView chipDefaultLost;
    private TextView chipDefaultFound;
    private RadioGroup rgTheme;
    private TextView tvRecentCount;
    private MaterialButton btnClearRecent;
    private TextView tvBackupInfo;
    private MaterialButton btnExportBackup;
    private MaterialButton btnImportBackup;
    private MaterialButton btnLogout;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_settings);

        spUtils = new SpUtils(this);
        backupManager = new BackupManager(this);

        initViews();
        applyWindowInsets();
        bindClick();
        loadSettings();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从个人资料页返回时刷新昵称、联系方式与头像
        refreshProfileCard();
        updateRecentCount();
    }

    private void initViews() {
        ivSettingsAvatar = findViewById(R.id.iv_settings_avatar);
        tvSettingsNickname = findViewById(R.id.tv_settings_nickname);
        tvSettingsContact = findViewById(R.id.tv_settings_contact);
        chipDefaultLost = findViewById(R.id.chip_default_lost);
        chipDefaultFound = findViewById(R.id.chip_default_found);
        rgTheme = findViewById(R.id.rg_theme);
        tvRecentCount = findViewById(R.id.tv_recent_count);
        btnClearRecent = findViewById(R.id.btn_clear_recent);
        tvBackupInfo = findViewById(R.id.tv_backup_info);
        btnExportBackup = findViewById(R.id.btn_export_backup);
        btnImportBackup = findViewById(R.id.btn_import_backup);
        btnLogout = findViewById(R.id.btn_logout);
    }

    /** 用 WindowInsets 处理状态栏与手势导航条遮挡 */
    private void applyWindowInsets() {
        View root = findViewById(R.id.settings_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }

    private void bindClick() {
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.card_profile).setOnClickListener(v ->
                startActivity(new Intent(this, ProfileActivity.class)));
        chipDefaultLost.setOnClickListener(v -> selectDefaultType(Constants.TYPE_LOST));
        chipDefaultFound.setOnClickListener(v -> selectDefaultType(Constants.TYPE_FOUND));
        btnClearRecent.setOnClickListener(v -> clearRecentViewed());
        btnExportBackup.setOnClickListener(v -> exportBackup());
        btnImportBackup.setOnClickListener(v -> confirmImportBackup());
        btnLogout.setOnClickListener(v -> confirmLogout());
    }

    /** 读取 SpUtils 中已保存值回填界面 */
    private void loadSettings() {
        refreshProfileCard();
        applyDefaultTypeSelection(spUtils.getDefaultType());
        applyThemeSelection(spUtils.getThemeMode());
        updateRecentCount();
        updateBackupInfo();
    }

    /** 刷新个人资料卡片：头像、昵称、联系方式 */
    private void refreshProfileCard() {
        tvSettingsNickname.setText(spUtils.getNickname());
        String contact = spUtils.getContact();
        if (contact == null || contact.trim().isEmpty()) {
            tvSettingsContact.setText(R.string.settings_contact_empty);
        } else {
            tvSettingsContact.setText(contact);
        }
        AvatarUtils.loadAvatar(this, ivSettingsAvatar);
    }

    private void applyDefaultTypeSelection(String type) {
        boolean isFound = Constants.TYPE_FOUND.equals(type);
        chipDefaultLost.setSelected(!isFound);
        chipDefaultFound.setSelected(isFound);
    }

    /** 选择默认发布类型并立即保存 */
    private void selectDefaultType(String type) {
        spUtils.setDefaultType(type);
        applyDefaultTypeSelection(type);
        Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show();
    }

    /** 根据已保存主题模式选中对应单选项 */
    private void applyThemeSelection(String mode) {
        int checkedId;
        if (Constants.THEME_LIGHT.equals(mode)) {
            checkedId = R.id.rb_theme_light;
        } else if (Constants.THEME_DARK.equals(mode)) {
            checkedId = R.id.rb_theme_dark;
        } else {
            checkedId = R.id.rb_theme_system;
        }
        rgTheme.setOnCheckedChangeListener(null);
        rgTheme.check(checkedId);
        rgTheme.setOnCheckedChangeListener((group, id) -> onThemeSelected(id));
    }

    /** 切换主题：写入 SpUtils.SP_THEME_MODE，并立即应用夜间模式 */
    private void onThemeSelected(int checkedId) {
        String mode;
        if (checkedId == R.id.rb_theme_light) {
            mode = Constants.THEME_LIGHT;
        } else if (checkedId == R.id.rb_theme_dark) {
            mode = Constants.THEME_DARK;
        } else {
            mode = Constants.THEME_SYSTEM;
        }
        if (mode.equals(spUtils.getThemeMode())) {
            return;
        }
        spUtils.setThemeMode(mode);
        Toast.makeText(getApplicationContext(), R.string.settings_theme_saved,
                Toast.LENGTH_SHORT).show();
        AppCompatDelegate.setDefaultNightMode(LostFoundApp.toNightMode(mode));
    }

    private void updateRecentCount() {
        int count = spUtils.getRecentViewedIds().size();
        tvRecentCount.setText(getString(R.string.settings_recent_count_format, count));
    }

    /** 清空最近浏览并通知主界面刷新 */
    private void clearRecentViewed() {
        spUtils.clearRecentViewed();
        updateRecentCount();
        Toast.makeText(this, R.string.settings_recent_cleared, Toast.LENGTH_SHORT).show();
        Intent changed = new Intent(Constants.ACTION_DATA_CHANGED);
        changed.setPackage(getPackageName());
        sendBroadcast(changed);
    }

    /** 刷新“最近备份”信息：文件名 + 时间 */
    private void updateBackupInfo() {
        File latest = backupManager.getLatestBackupFile();
        if (latest == null) {
            tvBackupInfo.setText(R.string.settings_backup_none);
            return;
        }
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                .format(new Date(latest.lastModified()));
        tvBackupInfo.setText(getString(R.string.settings_backup_info_format, latest.getName(), time));
    }

    /** 导出备份到应用专属外部目录并 Toast 文件名 */
    private void exportBackup() {
        BackupManager.Result result = backupManager.exportBackup();
        if (result.success) {
            Toast.makeText(this,
                    getString(R.string.settings_backup_export_success, result.fileName),
                    Toast.LENGTH_SHORT).show();
            updateBackupInfo();
        } else {
            Toast.makeText(this, result.errorMessage, Toast.LENGTH_SHORT).show();
        }
    }

    /** 导入备份前二次确认 */
    private void confirmImportBackup() {
        if (backupManager.getLatestBackupFile() == null) {
            Toast.makeText(this, R.string.settings_backup_not_found, Toast.LENGTH_SHORT).show();
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.settings_backup_import_title)
                .setMessage(R.string.settings_backup_import_confirm)
                .setNegativeButton(R.string.settings_backup_cancel, null)
                .setPositiveButton(R.string.settings_backup_import_ok, (d, which) -> doImportBackup())
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(ContextCompat.getColor(this, R.color.color_coral));
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                .setTextColor(ContextCompat.getColor(this, R.color.color_text_secondary));
    }

    /** 执行导入：成功则发送数据变更广播并 Toast 导入条数 */
    private void doImportBackup() {
        BackupManager.Result result = backupManager.importLatestBackup();
        if (result.success) {
            Intent changed = new Intent(Constants.ACTION_DATA_CHANGED);
            changed.setPackage(getPackageName());
            sendBroadcast(changed);
            Toast.makeText(this,
                    getString(R.string.settings_backup_import_success, result.itemCount),
                    Toast.LENGTH_SHORT).show();
            updateBackupInfo();
        } else {
            Toast.makeText(this, result.errorMessage, Toast.LENGTH_SHORT).show();
        }
    }

    /** 退出登录二次确认 */
    private void confirmLogout() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.settings_logout)
                .setMessage(R.string.settings_logout_confirm)
                .setNegativeButton(R.string.settings_backup_cancel, null)
                .setPositiveButton(R.string.settings_logout_ok, (d, which) -> logout())
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(ContextCompat.getColor(this, R.color.color_coral));
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                .setTextColor(ContextCompat.getColor(this, R.color.color_text_secondary));
    }

    /** 清除会话并清空返回栈跳转登录页，防止返回键回到已登录业务页 */
    private void logout() {
        spUtils.clearLoggedIn();
        Toast.makeText(this, R.string.settings_logout_success, Toast.LENGTH_SHORT).show();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
