package com.example.lostfound.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.lostfound.R;
import com.example.lostfound.model.Item;
import com.example.lostfound.util.Constants;
import com.example.lostfound.util.ImageUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 列表页适配器：展示卡片信息，点击查看详情，长按/更多按钮弹出快捷菜单。
 */
public class ItemAdapter extends RecyclerView.Adapter<ItemAdapter.ItemViewHolder> {

    /** 卡片交互回调 */
    public interface OnItemActionListener {
        void onItemClick(Item item);

        void onItemLongPress(Item item);
    }

    private final List<Item> items = new ArrayList<>();
    private final OnItemActionListener listener;
    private final long currentUserId;

    public ItemAdapter(OnItemActionListener listener, long currentUserId) {
        this.listener = listener;
        this.currentUserId = currentUserId;
    }

    /** 替换数据并刷新列表 */
    public void submitList(List<Item> data) {
        items.clear();
        if (data != null) {
            items.addAll(data);
        }
        notifyDataSetChanged();
    }

    /** 按位置读取当前数据，供 ItemTouchHelper 左滑删除使用 */
    public Item getItem(int position) {
        if (position < 0 || position >= items.size()) {
            return null;
        }
        return items.get(position);
    }

    @NonNull
    @Override
    public ItemViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_list_card, parent, false);
        return new ItemViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ItemViewHolder holder, int position) {
        holder.bind(items.get(position));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    /** 类别 emoji 映射 */
    public static String categoryEmoji(String category) {
        if (category == null) {
            return "📦";
        }
        switch (category) {
            case "证件":
                return "🆔";
            case "电子产品":
                return "🎧";
            case "书籍":
                return "📚";
            case "生活用品":
                return "🧴";
            default:
                return "📦";
        }
    }

    class ItemViewHolder extends RecyclerView.ViewHolder {

        private final ImageView ivPhoto;
        private final TextView tvTypeTag;
        private final TextView tvStatusTag;
        private final TextView tvTitle;
        private final TextView tvDescription;
        private final TextView tvLocation;
        private final TextView tvPublishTime;
        private final TextView tvContact;
        private final TextView tvPublisher;
        private final TextView btnMore;

        ItemViewHolder(@NonNull View itemView) {
            super(itemView);
            ivPhoto = itemView.findViewById(R.id.iv_item_photo);
            tvTypeTag = itemView.findViewById(R.id.tv_type_tag);
            tvStatusTag = itemView.findViewById(R.id.tv_status_tag);
            tvTitle = itemView.findViewById(R.id.tv_title);
            tvDescription = itemView.findViewById(R.id.tv_description);
            tvLocation = itemView.findViewById(R.id.tv_location);
            tvPublishTime = itemView.findViewById(R.id.tv_publish_time);
            tvContact = itemView.findViewById(R.id.tv_contact);
            tvPublisher = itemView.findViewById(R.id.tv_publisher);
            btnMore = itemView.findViewById(R.id.btn_more);
        }

        void bind(Item item) {
            Context context = itemView.getContext();

            // 物品缩略图：有本地照片显示圆角图，无图显示类别占位图
            ImageUtils.loadListThumbnail(context, ivPhoto,
                    item.getPhotoPath(), item.getCategory());
            tvTitle.setText(item.getTitle());

            // 描述摘要
            String desc = item.getDescription();
            if (desc == null || desc.trim().isEmpty()) {
                tvDescription.setText(R.string.list_description_empty);
            } else {
                tvDescription.setText(desc);
            }

            // 地点、时间、联系方式摘要
            String location = item.getLocation();
            if (location == null || location.trim().isEmpty()) {
                location = context.getString(R.string.list_location_empty);
            }
            tvLocation.setText(context.getString(R.string.list_location_format, location));
            tvPublishTime.setText(item.getPublishTime());
            tvContact.setText(context.getString(R.string.list_contact_format,
                    maskContact(context, item.getContact())));

            // 发布者：本人显示“我发布的”标签，非本人显示实际发布者昵称
            bindPublisher(context, item);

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

            itemView.setOnClickListener(v -> listener.onItemClick(item));
            itemView.setOnLongClickListener(v -> {
                listener.onItemLongPress(item);
                return true;
            });
            btnMore.setOnClickListener(v -> listener.onItemLongPress(item));
        }

        /** 发布者标签：本人显示“我发布的”，非本人显示解析好的发布者昵称 */
        private void bindPublisher(Context context, Item item) {
            if (item.getUserId() == currentUserId) {
                tvPublisher.setText(R.string.publisher_mine);
                tvPublisher.setTextColor(context.getColor(R.color.color_tag_found));
            } else {
                String nickname = item.getPublisherName();
                if (nickname == null || nickname.trim().isEmpty()) {
                    nickname = context.getString(R.string.detail_publisher_unknown);
                }
                tvPublisher.setText(context.getString(R.string.list_publisher_format, nickname));
                tvPublisher.setTextColor(context.getColor(R.color.color_text_secondary));
            }
        }
    }

    /** 联系方式摘要：留空提示未填写，长度足够时隐藏中间数字 */
    private String maskContact(Context context, String contact) {
        if (contact == null || contact.trim().isEmpty()) {
            return context.getString(R.string.list_contact_empty);
        }
        String value = contact.trim();
        if (value.length() >= 7) {
            return value.substring(0, 3) + "****" + value.substring(value.length() - 4);
        }
        return value;
    }
}
