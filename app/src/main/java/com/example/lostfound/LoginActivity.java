package com.example.lostfound;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.lostfound.dao.UserDao;
import com.example.lostfound.model.User;
import com.example.lostfound.util.Constants;
import com.example.lostfound.util.PasswordUtils;
import com.example.lostfound.util.SpUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/**
 * 登录 / 注册入口页（LAUNCHER）：
 * - onCreate 最先检查 SpUtils.isLoggedIn()，已登录直接进入 MainActivity；
 * - 登录成功/注册成功写入会话并同步当前用户资料到 SpUtils，之后启动主界面；
 * - 密码使用 PasswordUtils SHA-256 哈希后与数据库比对，不保存明文。
 */
public class LoginActivity extends AppCompatActivity {

    private SpUtils spUtils;
    private UserDao userDao;
    private boolean registerMode = false;

    private TextView tabLogin;
    private TextView tabRegister;
    private TextInputLayout tilAccount;
    private TextInputLayout tilPassword;
    private TextInputLayout tilConfirmPassword;
    private TextInputLayout tilRegisterNickname;
    private TextInputLayout tilRegisterContact;
    private TextInputEditText etAccount;
    private TextInputEditText etPassword;
    private TextInputEditText etConfirmPassword;
    private TextInputEditText etRegisterNickname;
    private TextInputEditText etRegisterContact;
    private LinearLayout llRegisterFields;
    private MaterialButton btnSubmit;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        spUtils = new SpUtils(this);

        // 已登录：不停留登录页，直接进入主界面
        if (spUtils.isLoggedIn()) {
            goMain();
            return;
        }

        // 首次进入触发 DbHelper 建库与种子账号初始化
        userDao = new UserDao(this);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_login);

        initViews();
        applyWindowInsets();
        bindClick();
        updateModeUi();
    }

    private void initViews() {
        tabLogin = findViewById(R.id.tab_login);
        tabRegister = findViewById(R.id.tab_register);
        tilAccount = findViewById(R.id.til_account);
        tilPassword = findViewById(R.id.til_password);
        tilConfirmPassword = findViewById(R.id.til_confirm_password);
        tilRegisterNickname = findViewById(R.id.til_register_nickname);
        tilRegisterContact = findViewById(R.id.til_register_contact);
        etAccount = findViewById(R.id.et_account);
        etPassword = findViewById(R.id.et_password);
        etConfirmPassword = findViewById(R.id.et_confirm_password);
        etRegisterNickname = findViewById(R.id.et_register_nickname);
        etRegisterContact = findViewById(R.id.et_register_contact);
        llRegisterFields = findViewById(R.id.ll_register_fields);
        btnSubmit = findViewById(R.id.btn_submit);
    }

    /** EdgeToEdge 下处理状态栏/导航栏/输入法遮挡 */
    private void applyWindowInsets() {
        View root = findViewById(R.id.login_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }

    private void bindClick() {
        tabLogin.setOnClickListener(v -> setMode(false));
        tabRegister.setOnClickListener(v -> setMode(true));
        btnSubmit.setOnClickListener(v -> submit());
    }

    private void setMode(boolean register) {
        if (registerMode == register) {
            return;
        }
        registerMode = register;
        clearErrors();
        updateModeUi();
    }

    private void updateModeUi() {
        tabLogin.setSelected(!registerMode);
        tabRegister.setSelected(registerMode);
        llRegisterFields.setVisibility(registerMode ? View.VISIBLE : View.GONE);
        btnSubmit.setText(registerMode ? R.string.login_btn_register : R.string.login_btn_login);
    }

    private void clearErrors() {
        tilAccount.setError(null);
        tilPassword.setError(null);
        tilConfirmPassword.setError(null);
        tilRegisterNickname.setError(null);
        tilRegisterContact.setError(null);
    }

    /** 校验并执行登录或注册 */
    private void submit() {
        clearErrors();

        String account = etAccount.getText().toString().trim();
        String password = etPassword.getText().toString();
        boolean valid = true;

        if (account.isEmpty()) {
            tilAccount.setError(getString(R.string.error_account_required));
            valid = false;
        }
        if (password.trim().isEmpty()) {
            tilPassword.setError(getString(R.string.error_password_required));
            valid = false;
        } else if (password.length() < 6) {
            tilPassword.setError(getString(R.string.error_password_too_short));
            valid = false;
        }

        String nickname = "";
        String contact = "";
        if (registerMode) {
            String confirmPassword = etConfirmPassword.getText().toString();
            nickname = etRegisterNickname.getText().toString().trim();
            contact = etRegisterContact.getText().toString().trim();

            if (confirmPassword.isEmpty()) {
                tilConfirmPassword.setError(getString(R.string.error_confirm_password_required));
                valid = false;
            } else if (!confirmPassword.equals(password)) {
                tilConfirmPassword.setError(getString(R.string.error_password_mismatch));
                valid = false;
            }
            if (nickname.isEmpty()) {
                tilRegisterNickname.setError(getString(R.string.settings_error_nickname));
                valid = false;
            }
            if (contact.isEmpty()) {
                tilRegisterContact.setError(getString(R.string.error_contact_required));
                valid = false;
            }
        }
        if (!valid) {
            return;
        }

        String passwordHash = PasswordUtils.hashPassword(password);
        if (registerMode) {
            if (userDao.queryByAccount(account) != null) {
                tilAccount.setError(getString(R.string.register_error_exists));
                Toast.makeText(this, R.string.register_error_exists, Toast.LENGTH_SHORT).show();
                return;
            }
            long newUserId = userDao.registerUser(account, passwordHash, nickname, contact);
            if (newUserId <= 0) {
                Toast.makeText(this, R.string.register_error_failed, Toast.LENGTH_SHORT).show();
                return;
            }
            User user = userDao.getUserById(newUserId);
            onAuthSuccess(user, account, true);
        } else {
            User user = userDao.login(account, passwordHash);
            if (user == null) {
                Toast.makeText(this, R.string.login_error_invalid, Toast.LENGTH_SHORT).show();
                return;
            }
            onAuthSuccess(user, account, false);
        }
    }

    /** 认证成功：写入会话、同步当前用户资料并进入主界面 */
    private void onAuthSuccess(User user, String account, boolean fromRegister) {
        if (user == null) {
            Toast.makeText(this,
                    fromRegister ? R.string.register_error_failed : R.string.login_error_invalid,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        spUtils.setLoggedIn(user.getId(), account);
        spUtils.setNickname(user.getNickname());
        spUtils.setContact(user.getContact());
        Toast.makeText(this,
                fromRegister ? R.string.register_success : R.string.login_success,
                Toast.LENGTH_SHORT).show();
        goMain();
    }

    private void goMain() {
        Intent intent = new Intent(this, MainActivity.class);
        startActivity(intent);
        finish();
    }
}
