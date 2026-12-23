package com.example.lostfound;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.lostfound.adapter.ItemAdapter;
import com.example.lostfound.dao.ItemDao;
import com.example.lostfound.db.DbHelper;
import com.example.lostfound.model.Item;
import com.example.lostfound.util.AvatarUtils;
import com.example.lostfound.util.Constants;
import com.example.lostfound.util.ImageUtils;
import com.example.lostfound.util.SpUtils;

import java.util.List;

public class MainActivity extends AppCompatActivity {

    private ItemDao itemDao;
    private SpUtils spUtils;

    private TextView tvGreetingNickname;
    private TextView tvGreetingSub;
    private android.widget.ImageView ivMainAvatar;
    private android.widget.ImageView ivHeaderAvatar;
    private TextView tvStatPending;
    private TextView tvStatResolved;
    private TextView tvStatMine;
    private LinearLayout llRecentContainer;
    private View tvRecentEmpty;
    private LinearLayout llLatestContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        // 首次访问 DbHelper 触发建库与种子数据
        DbHelper.getInstance(this);

        itemDao = new ItemDao(this);
        spUtils = new SpUtils(this);

        initViews();
        applyWindowInsets();
        bindClick();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshData();
    }

    private void initViews() {
        tvGreetingNickname = findViewById(R.id.tv_greeting_nickname);
        tvGreetingSub = findViewById(R.id.tv_greeting_sub);
        ivMainAvatar = findViewById(R.id.iv_main_avatar);
        ivHeaderAvatar = findViewById(R.id.iv_header_avatar);
        tvStatPending = findViewById(R.id.tv_stat_pending);
        tvStatResolved = findViewById(R.id.tv_stat_resolved);
        tvStatMine = findViewById(R.id.tv_stat_mine);
        llRecentContainer = findViewById(R.id.ll_recent_container);
        tvRecentEmpty = findViewById(R.id.tv_recent_empty);
        llLatestContainer = findViewById(R.id.ll_latest_container);
    }

    /** 用 WindowInsets 处理状态栏与导航栏遮挡 */
    private void applyWindowInsets() {
        View root = findViewById(R.id.main);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            findViewById(R.id.scroll_view).setPadding(0, bars.top, 0, 0);
            findViewById(R.id.bottom_nav).setPadding(0, 0, 0, bars.bottom);
            return insets;
        });
    }

    private void bindClick() {
        findViewById(R.id.card_lost).setOnClickListener(v -> openPublish(Constants.TYPE_LOST));
        findViewById(R.id.card_found).setOnClickListener(v -> openPublish(Constants.TYPE_FOUND));
        findViewById(R.id.card_assistant).setOnClickListener(v ->
                startActivity(new Intent(this, ChatActivity.class)));
        // 通用发布入口：不传固定类型、不锁定，由发布页读取默认发布类型并允许切换
        findViewById(R.id.fab_publish).setOnClickListener(v ->
                startActivity(new Intent(this, EditItemActivity.class)));
        findViewById(R.id.nav_list).setOnClickListener(v ->
                startActivity(new Intent(this, ItemListActivity.class)));
        findViewById(R.id.nav_settings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));

        // 顶部头像 / 问候卡头像：进入设置（个人资料入口）
        findViewById(R.id.iv_header_avatar).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.iv_main_avatar).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));

        // 搜索快捷入口与“查看全部”：进入列表页
        findViewById(R.id.tv_search_entry).setOnClickListener(v ->
                startActivity(new Intent(this, ItemListActivity.class)));
        findViewById(R.id.tv_recent_more).setOnClickListener(v ->
                startActivity(new Intent(this, ItemListActivity.class)));
        findViewById(R.id.tv_latest_more).setOnClickListener(v ->
                startActivity(new Intent(this, ItemListActivity.class)));
        findViewById(R.id.tv_recent_empty).setOnClickListener(v ->
                startActivity(new Intent(this, ItemListActivity.class)));

        // 快捷入口横排
        findViewById(R.id.shortcut_mine).setOnClickListener(v ->
                startActivity(new Intent(this, ItemListActivity.class)));
        findViewById(R.id.shortcut_assistant).setOnClickListener(v ->
                startActivity(new Intent(this, ChatActivity.class)));
    }

    /** 「我丢了东西 / 我捡到东西」入口：进入发布页并锁定入口对应类型 */
    private void openPublish(String type) {
        Intent intent = new Intent(this, EditItemActivity.class);
        intent.putExtra(Constants.EXTRA_PRESET_TYPE, type);
        intent.putExtra(Constants.EXTRA_TYPE_LOCKED, true);
        startActivity(intent);
    }

    private void openDetail(long id) {
        Intent intent = new Intent(this, ItemDetailActivity.class);
        intent.putExtra(Constants.EXTRA_ITEM_ID, id);
        startActivity(intent);
    }

    /** 统计：待认领 / 已找回 / 我发布的（默认用户 id） */
    private void refreshData() {
        AvatarUtils.loadAvatar(this, ivMainAvatar);
        AvatarUtils.loadAvatar(this, ivHeaderAvatar);
        tvGreetingNickname.setText(
                getString(R.string.greeting_nickname_format, spUtils.getNickname()));

        int pending = itemDao.countByStatus(Constants.STATUS_PENDING);
        int resolved = itemDao.countByStatus(Constants.STATUS_RESOLVED);
        // 我发布的：按当前用户 id 精确统计，不用估算
        int mine = itemDao.countByUserId(spUtils.getCurrentUserId());

        tvStatPending.setText(String.valueOf(pending));
        tvStatResolved.setText(String.valueOf(resolved));
        tvStatMine.setText(String.valueOf(mine));
        tvGreetingSub.setText(pending > 0
                ? getString(R.string.home_greeting_sub, pending)
                : getString(R.string.home_greeting_sub_zero));

        loadRecentViewed();
        loadLatestItems();
    }

    /** 最近浏览：读 SpUtils 最近浏览 id，用 ItemDao 查标题（最多 10 条） */
    private void loadRecentViewed() {
        llRecentContainer.removeAllViews();
        List<Long> ids = spUtils.getRecentViewedIds();
        boolean has = false;
        for (Long id : ids) {
            Item item = itemDao.queryById(id);
            if (item == null) {
                continue;
            }
            has = true;
            TextView chip = (TextView) getLayoutInflater()
                    .inflate(R.layout.item_chip, llRecentContainer, false);
            // 带类别小图标（emoji）+ 标题，超长由布局省略
            chip.setText(ItemAdapter.categoryEmoji(item.getCategory()) + " " + item.getTitle());
            chip.setOnClickListener(v -> openDetail(item.getId()));
            llRecentContainer.addView(chip);
        }
        tvRecentEmpty.setVisibility(has ? View.GONE : View.VISIBLE);
    }

    /** 最新 4 条信息预览 */
    private void loadLatestItems() {
        llLatestContainer.removeAllViews();
        List<Item> latest = itemDao.getLatestItems(4);
        for (Item item : latest) {
            llLatestContainer.addView(buildLatestRow(item));
        }
    }

    private View buildLatestRow(Item item) {
        View row = getLayoutInflater().inflate(R.layout.item_latest_row, llLatestContainer, false);
        android.widget.ImageView photo = row.findViewById(R.id.iv_latest_photo);
        TextView tag = row.findViewById(R.id.tv_type_tag);
        TextView statusTag = row.findViewById(R.id.tv_status_tag);
        TextView mineBadge = row.findViewById(R.id.tv_mine_badge);
        TextView title = row.findViewById(R.id.tv_title);
        TextView desc = row.findViewById(R.id.tv_desc);
        TextView meta = row.findViewById(R.id.tv_meta);

        // 最新信息缩略图：有图显示圆角照片，无图显示类别占位图
        ImageUtils.loadMainThumbnail(this, photo, item.getPhotoPath(), item.getCategory());

        boolean isFound = Constants.TYPE_FOUND.equals(item.getType());
        if (isFound) {
            tag.setText(R.string.type_found);
            tag.setBackgroundResource(R.drawable.bg_tag_found);
        } else {
            tag.setText(R.string.type_lost);
            tag.setBackgroundResource(R.drawable.bg_tag_lost);
        }

        boolean resolved = Constants.STATUS_RESOLVED.equals(item.getStatus());
        if (resolved) {
            statusTag.setText(isFound ? R.string.status_found_resolved : R.string.status_resolved);
            statusTag.setBackgroundResource(R.drawable.bg_tag_resolved);
            statusTag.setTextColor(ContextCompat.getColor(this, R.color.white));
        } else {
            statusTag.setText(R.string.status_pending);
            statusTag.setBackgroundResource(R.drawable.bg_tag_pending);
            statusTag.setTextColor(ContextCompat.getColor(this, R.color.color_on_primary));
        }

        boolean mine = item.getUserId() == spUtils.getCurrentUserId();
        mineBadge.setVisibility(mine ? View.VISIBLE : View.GONE);

        title.setText(item.getTitle());
        String description = item.getDescription() == null ? "" : item.getDescription().trim();
        desc.setText(description);
        desc.setVisibility(description.isEmpty() ? View.GONE : View.VISIBLE);
        meta.setText(getString(R.string.latest_meta, item.getCategory(), item.getLocation())
                + " · " + shortTime(item.getPublishTime()));
        row.setOnClickListener(v -> openDetail(item.getId()));
        return row;
    }

    /** 截取发布时间 MM-dd HH:mm，避免首页元信息过长 */
    private String shortTime(String publishTime) {
        if (publishTime == null) {
            return "";
        }
        String value = publishTime.trim();
        if (value.length() >= 16) {
            return value.substring(5, 16);
        }
        return value;
    }
}
