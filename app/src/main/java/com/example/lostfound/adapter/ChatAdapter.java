package com.example.lostfound.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.lostfound.R;

import java.util.ArrayList;
import java.util.List;

/**
 * 聊天消息适配器：用户消息靠右（主色气泡），机器人消息靠左（卡片色气泡）。
 */
public class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.MessageViewHolder> {

    public static final String ROLE_USER = "user";
    public static final String ROLE_BOT = "bot";

    private static final int VIEW_TYPE_USER = 0;
    private static final int VIEW_TYPE_BOT = 1;

    /** 聊天消息 */
    public static class Message {
        public final String role;
        public final String content;

        public Message(String role, String content) {
            this.role = role;
            this.content = content;
        }
    }

    private final List<Message> messages = new ArrayList<>();

    /** 替换全部消息 */
    public void submitList(List<Message> data) {
        messages.clear();
        if (data != null) {
            messages.addAll(data);
        }
        notifyDataSetChanged();
    }

    /** 追加一条消息 */
    public void addMessage(Message message) {
        messages.add(message);
        notifyItemInserted(messages.size() - 1);
    }

    /** 移除最早的一条消息（超出历史上限时使用） */
    public void removeFirst() {
        if (messages.isEmpty()) {
            return;
        }
        messages.remove(0);
        notifyItemRemoved(0);
    }

    @Override
    public int getItemViewType(int position) {
        return ROLE_USER.equals(messages.get(position).role) ? VIEW_TYPE_USER : VIEW_TYPE_BOT;
    }

    @NonNull
    @Override
    public MessageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        int layoutId = viewType == VIEW_TYPE_USER
                ? R.layout.item_chat_user : R.layout.item_chat_bot;
        View view = LayoutInflater.from(parent.getContext()).inflate(layoutId, parent, false);
        return new MessageViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull MessageViewHolder holder, int position) {
        holder.tvMessage.setText(messages.get(position).content);
    }

    @Override
    public int getItemCount() {
        return messages.size();
    }

    static class MessageViewHolder extends RecyclerView.ViewHolder {
        final TextView tvMessage;

        MessageViewHolder(@NonNull View itemView) {
            super(itemView);
            tvMessage = itemView.findViewById(R.id.tv_message);
        }
    }
}
