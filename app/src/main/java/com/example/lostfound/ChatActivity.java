package com.example.lostfound;

import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.lostfound.adapter.ChatAdapter;
import com.example.lostfound.dao.ItemDao;
import com.example.lostfound.util.ChatRuleEngine;
import com.example.lostfound.util.Constants;
import com.example.lostfound.util.SpUtils;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;

/**
 * 失物招领小助手：本地规则问答，支持快捷问题、聊天记录持久化（最近 20 条）与清空。
 */
public class ChatActivity extends AppCompatActivity {

    private SpUtils spUtils;
    private ChatRuleEngine ruleEngine;
    private ChatAdapter adapter;

    private RecyclerView rvMessages;
    private EditText etInput;
    private MaterialButton btnSend;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_chat);

        spUtils = new SpUtils(this);
        ruleEngine = new ChatRuleEngine(new ItemDao(this));

        initViews();
        applyWindowInsets();
        setupRecycler();
        setupQuickChips();
        bindClick();
        loadHistory();
    }

    private void initViews() {
        rvMessages = findViewById(R.id.rv_chat);
        etInput = findViewById(R.id.et_chat_input);
        btnSend = findViewById(R.id.btn_send);
    }

    /** 用 WindowInsets 处理状态栏与手势导航条遮挡 */
    private void applyWindowInsets() {
        View root = findViewById(R.id.chat_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }

    private void setupRecycler() {
        adapter = new ChatAdapter();
        rvMessages.setLayoutManager(new LinearLayoutManager(this));
        rvMessages.setAdapter(adapter);
    }

    /** 快捷问题 Chip：点击直接发送对应问题 */
    private void setupQuickChips() {
        int[] chipIds = {
                R.id.chip_q_publish,
                R.id.chip_q_search,
                R.id.chip_q_contact,
                R.id.chip_q_resolve
        };
        for (int chipId : chipIds) {
            TextView chip = findViewById(chipId);
            chip.setOnClickListener(v -> sendMessage(chip.getText().toString()));
        }
    }

    private void bindClick() {
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_clear_chat).setOnClickListener(v -> confirmClearHistory());
        btnSend.setOnClickListener(v -> sendMessage(etInput.getText().toString()));
        etInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND
                    || actionId == EditorInfo.IME_ACTION_DONE) {
                sendMessage(etInput.getText().toString());
                return true;
            }
            return false;
        });
    }

    /** 加载 SpUtils 中保存的历史聊天记录；为空时展示欢迎语（不写入记录） */
    private void loadHistory() {
        List<SpUtils.ChatRecord> records = spUtils.getChatRecords();
        List<ChatAdapter.Message> messages = new ArrayList<>();
        for (SpUtils.ChatRecord record : records) {
            String role = ChatAdapter.ROLE_USER.equals(record.role)
                    ? ChatAdapter.ROLE_USER : ChatAdapter.ROLE_BOT;
            messages.add(new ChatAdapter.Message(role, record.content));
        }
        adapter.submitList(messages);
        if (messages.isEmpty()) {
            adapter.addMessage(new ChatAdapter.Message(ChatAdapter.ROLE_BOT, ChatRuleEngine.WELCOME));
        }
        scrollToBottom();
    }

    /** 发送消息：空输入不发送；用户消息与规则回复都写入 SpUtils */
    private void sendMessage(String text) {
        String content = text == null ? "" : text.trim();
        if (content.isEmpty()) {
            return;
        }

        appendMessage(ChatAdapter.ROLE_USER, content);
        spUtils.addChatRecord(ChatAdapter.ROLE_USER, content);

        String reply = ruleEngine.reply(content);
        appendMessage(ChatAdapter.ROLE_BOT, reply);
        spUtils.addChatRecord(ChatAdapter.ROLE_BOT, reply);

        etInput.setText("");
    }

    private void appendMessage(String role, String content) {
        adapter.addMessage(new ChatAdapter.Message(role, content));
        // 界面与 SpUtils 保持一致：只保留最近 MAX_CHAT_HISTORY 条
        while (adapter.getItemCount() > Constants.MAX_CHAT_HISTORY) {
            adapter.removeFirst();
        }
        scrollToBottom();
    }

    private void scrollToBottom() {
        if (adapter.getItemCount() > 0) {
            rvMessages.scrollToPosition(adapter.getItemCount() - 1);
        }
    }

    /** 清空聊天记录确认弹窗 */
    private void confirmClearHistory() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setMessage(R.string.chat_clear_confirm)
                .setNegativeButton(R.string.chat_clear_cancel, null)
                .setPositiveButton(R.string.chat_clear_ok, (d, which) -> clearHistory())
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(ContextCompat.getColor(this, R.color.color_coral));
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                .setTextColor(ContextCompat.getColor(this, R.color.color_text_secondary));
    }

    private void clearHistory() {
        spUtils.clearChatHistory();
        adapter.submitList(new ArrayList<>());
        adapter.addMessage(new ChatAdapter.Message(ChatAdapter.ROLE_BOT, ChatRuleEngine.WELCOME));
        scrollToBottom();
    }
}
