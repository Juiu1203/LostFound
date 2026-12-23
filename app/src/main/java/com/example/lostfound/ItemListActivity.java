package com.example.lostfound;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.lostfound.adapter.ItemAdapter;
import com.example.lostfound.dao.ItemDao;
import com.example.lostfound.dao.UserDao;
import com.example.lostfound.model.Item;
import com.example.lostfound.model.User;
import com.example.lostfound.util.Constants;
import com.example.lostfound.util.SpUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 列表 / 搜索筛选页：关键词 LIKE 搜索 + 类型/状态/类别组合筛选，
 * 支持下拉刷新、左滑删除、长按快捷菜单（编辑 / 标记已找回 / 删除）与广播刷新。
 */
public class ItemListActivity extends AppCompatActivity implements ItemAdapter.OnItemActionListener {

    private static final int ACTION_EDIT = 1;
    private static final int ACTION_MARK_RESOLVED = 2;
    private static final int ACTION_DELETE = 3;
    private static final int ACTION_VIEW_DETAIL = 4;
    private static final int ACTION_CONTACT = 5;

    private ItemDao itemDao;
    private UserDao userDao;
    private SpUtils spUtils;
    private ItemAdapter adapter;

    private SwipeRefreshLayout swipeRefresh;
    private EditText etSearch;
    private RecyclerView rvItems;
    private LinearLayout llEmpty;

    private TextView[] typeChips;
    private TextView[] categoryChips;

    // 当前筛选条件：null 表示不过滤
    private String filterType;
    private String filterStatus;
    private String filterCategory;

    private boolean receiverRegistered = false;

    // 左滑删除背景绘制资源
    private Paint swipeBgPaint;
    private Paint swipeTextPaint;
    private Drawable swipeDeleteIcon;
    private int swipeDeleteIconSize;
    private int swipeDeleteIconGap;
    private int swipeTextPadding;

    /** 收到数据变更广播后重新查询刷新 */
    /** RecyclerView 原始底部 padding（dp 转 px），用于叠加导航栏高度 */
    private int rvBasePaddingBottom;

    private final BroadcastReceiver dataChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            loadItems();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_item_list);

        itemDao = new ItemDao(this);
        userDao = new UserDao(this);
        spUtils = new SpUtils(this);

        initSwipeResources();
        initViews();
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        applyWindowInsets();
        setupRecycler();
        setupSwipeRefresh();
        setupSwipeToDelete();
        setupSearch();
        setupChips();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(this, dataChangeReceiver,
                    new IntentFilter(Constants.ACTION_DATA_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED);
            receiverRegistered = true;
        }
        loadItems();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (receiverRegistered) {
            unregisterReceiver(dataChangeReceiver);
            receiverRegistered = false;
        }
    }

    private void initViews() {
        swipeRefresh = findViewById(R.id.swipe_refresh);
        etSearch = findViewById(R.id.et_search);
        rvItems = findViewById(R.id.rv_items);
        llEmpty = findViewById(R.id.ll_empty);

        rvBasePaddingBottom = rvItems.getPaddingBottom();
        // 允许列表内容滚动穿过底部 padding 区域，避免卡片被裁切
        rvItems.setClipToPadding(false);
    }

    /** 用 WindowInsets 处理状态栏与手势导航条遮挡 */
    private void applyWindowInsets() {
        View root = findViewById(R.id.list_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            // 顶部/左右安全区：返回栏与“全部信息”标题不被状态栏或挖孔裁切
            v.setPadding(bars.left, bars.top, bars.right, 0);

            // 底部导航栏安全区：通过 RecyclerView 底部 padding 让最后一张卡片完整可见
            if (rvItems != null) {
                rvItems.setPadding(
                        rvItems.getPaddingLeft(),
                        rvItems.getPaddingTop(),
                        rvItems.getPaddingRight(),
                        rvBasePaddingBottom + bars.bottom);
            }

            // 空状态在视觉上略高于手势导航条
            if (llEmpty != null) {
                ViewGroup.LayoutParams params = llEmpty.getLayoutParams();
                if (params instanceof FrameLayout.LayoutParams) {
                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) params;
                    lp.bottomMargin = bars.bottom;
                    llEmpty.setLayoutParams(lp);
                }
            }
            return insets;
        });
    }

    private void setupRecycler() {
        adapter = new ItemAdapter(this, spUtils.getCurrentUserId());
        rvItems.setLayoutManager(new LinearLayoutManager(this));
        rvItems.setAdapter(adapter);
    }

    /** 下拉刷新：沿用当前搜索/筛选条件重新查询 SQLite */
    private void setupSwipeRefresh() {
        swipeRefresh.setColorSchemeResources(R.color.color_primary, R.color.color_primary_dark);
        swipeRefresh.setProgressBackgroundColorSchemeResource(R.color.color_card);
        swipeRefresh.setOnRefreshListener(() -> {
            loadItems();
            swipeRefresh.setRefreshing(false);
            Toast.makeText(this, R.string.list_refreshed, Toast.LENGTH_SHORT).show();
        });
    }

    /** 初始化左滑删除背景的画笔、图标与尺寸 */
    private void initSwipeResources() {
        float density = getResources().getDisplayMetrics().density;
        float scaledDensity = getResources().getDisplayMetrics().scaledDensity;

        swipeBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        swipeBgPaint.setStyle(Paint.Style.FILL);
        swipeBgPaint.setColor(ContextCompat.getColor(this, R.color.color_coral));

        swipeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        swipeTextPaint.setTextSize(14 * scaledDensity);
        swipeTextPaint.setTypeface(Typeface.DEFAULT_BOLD);
        swipeTextPaint.setColor(ContextCompat.getColor(this, R.color.color_on_primary));

        swipeDeleteIconSize = (int) (22 * density);
        swipeDeleteIconGap = (int) (6 * density);
        swipeTextPadding = (int) (20 * density);

        swipeDeleteIcon = ContextCompat.getDrawable(this, R.drawable.ic_delete);
        if (swipeDeleteIcon != null) {
            swipeDeleteIcon = DrawableCompat.wrap(swipeDeleteIcon.mutate());
            DrawableCompat.setTint(swipeDeleteIcon,
                    ContextCompat.getColor(this, R.color.color_on_primary));
        }
    }

    /** 左滑删除：自定义 onChildDraw 绘制珊瑚橙背景 + 图标文字 */
    private void setupSwipeToDelete() {
        ItemTouchHelper.SimpleCallback callback =
                new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
                    @Override
                    public boolean onMove(@NonNull RecyclerView recyclerView,
                                          @NonNull RecyclerView.ViewHolder viewHolder,
                                          @NonNull RecyclerView.ViewHolder target) {
                        return false;
                    }

                    @Override
                    public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder,
                                         int direction) {
                        int position = viewHolder.getBindingAdapterPosition();
                        if (position == RecyclerView.NO_POSITION) {
                            return;
                        }
                        Item item = adapter.getItem(position);
                        // 先让卡片恢复原位置，取消删除时无需额外处理
                        viewHolder.itemView.setTranslationX(0f);
                        viewHolder.itemView.setAlpha(1f);
                        adapter.notifyItemChanged(position);
                        if (item == null) {
                            return;
                        }
                        if (spUtils.isCurrentUserItem(item)) {
                            confirmDelete(item);
                        } else {
                            // 非本人记录不允许左滑删除
                            Toast.makeText(ItemListActivity.this,
                                    R.string.list_only_owner_delete, Toast.LENGTH_SHORT).show();
                        }
                    }

                    @Override
                    public void onChildDraw(@NonNull Canvas c,
                                            @NonNull RecyclerView recyclerView,
                                            @NonNull RecyclerView.ViewHolder viewHolder,
                                            float dX, float dY, int actionState,
                                            boolean isCurrentlyActive) {
                        if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE && dX < 0) {
                            drawSwipeBackground(c, viewHolder.itemView, dX);
                        }
                        super.onChildDraw(c, recyclerView, viewHolder, dX, dY,
                                actionState, isCurrentlyActive);
                    }
                };
        new ItemTouchHelper(callback).attachToRecyclerView(rvItems);
    }

    /** 绘制左滑露出的删除背景（珊瑚橙底 + 删除图标 + “删除”文字） */
    private void drawSwipeBackground(Canvas canvas, View itemView, float dX) {
        float right = itemView.getRight();
        float left = right + dX;
        if (left < itemView.getLeft()) {
            left = itemView.getLeft();
        }
        float top = itemView.getTop();
        float bottom = itemView.getBottom();

        canvas.drawRect(left, top, right, bottom, swipeBgPaint);

        String label = getString(R.string.menu_delete);
        float textWidth = swipeTextPaint.measureText(label);
        float textX = right - swipeTextPadding - textWidth;
        float centerY = (top + bottom) / 2f;
        Paint.FontMetrics fm = swipeTextPaint.getFontMetrics();
        float baseline = centerY - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(label, textX, baseline, swipeTextPaint);

        if (swipeDeleteIcon != null) {
            int iconRight = (int) (textX - swipeDeleteIconGap);
            int iconLeft = iconRight - swipeDeleteIconSize;
            int iconTop = (int) (centerY - swipeDeleteIconSize / 2f);
            swipeDeleteIcon.setBounds(iconLeft, iconTop,
                    iconRight, iconTop + swipeDeleteIconSize);
            swipeDeleteIcon.draw(canvas);
        }
    }

    private void setupSearch() {
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                // 无需处理
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                // 无需处理
            }

            @Override
            public void afterTextChanged(Editable s) {
                loadItems();
            }
        });
    }

    /** 初始化类型与类别 Chip，读取 extra_filter_type 自动选中对应项 */
    private void setupChips() {
        typeChips = new TextView[]{
                findViewById(R.id.chip_type_all),
                findViewById(R.id.chip_type_lost),
                findViewById(R.id.chip_type_found),
                findViewById(R.id.chip_type_resolved)
        };
        for (int i = 0; i < typeChips.length; i++) {
            final int index = i;
            typeChips[i].setOnClickListener(v -> {
                applyTypeFilter(index);
                loadItems();
            });
        }

        categoryChips = new TextView[]{
                findViewById(R.id.chip_category_all),
                findViewById(R.id.chip_category_id),
                findViewById(R.id.chip_category_electronics),
                findViewById(R.id.chip_category_books),
                findViewById(R.id.chip_category_life),
                findViewById(R.id.chip_category_other)
        };
        for (int i = 0; i < categoryChips.length; i++) {
            final int index = i;
            categoryChips[i].setOnClickListener(v -> {
                applyCategoryFilter(index);
                loadItems();
            });
        }

        String extraType = getIntent().getStringExtra(Constants.EXTRA_FILTER_TYPE);
        int initialTypeIndex = 0;
        if (Constants.TYPE_LOST.equals(extraType)) {
            initialTypeIndex = 1;
        } else if (Constants.TYPE_FOUND.equals(extraType)) {
            initialTypeIndex = 2;
        } else if (Constants.STATUS_RESOLVED.equals(extraType)) {
            initialTypeIndex = 3;
        }
        applyTypeFilter(initialTypeIndex);
        applyCategoryFilter(0);
    }

    /** 类型 Chip：全部 / 寻物 / 招领 / 已找回 */
    private void applyTypeFilter(int index) {
        for (int i = 0; i < typeChips.length; i++) {
            typeChips[i].setSelected(i == index);
        }
        switch (index) {
            case 1:
                filterType = Constants.TYPE_LOST;
                filterStatus = null;
                break;
            case 2:
                filterType = Constants.TYPE_FOUND;
                filterStatus = null;
                break;
            case 3:
                filterType = null;
                filterStatus = Constants.STATUS_RESOLVED;
                break;
            default:
                filterType = null;
                filterStatus = null;
                break;
        }
    }

    /** 类别 Chip：全部 / Constants.CATEGORIES */
    private void applyCategoryFilter(int index) {
        for (int i = 0; i < categoryChips.length; i++) {
            categoryChips[i].setSelected(i == index);
        }
        if (index >= 1 && index <= Constants.CATEGORIES.length) {
            filterCategory = Constants.CATEGORIES[index - 1];
        } else {
            filterCategory = null;
        }
    }

    /** 查询并刷新列表：有关键词用 LIKE 搜索，再叠加组合筛选 */
    private void loadItems() {
        String keyword = etSearch.getText().toString().trim();
        List<Item> result;
        if (keyword.isEmpty()) {
            result = itemDao.filterByTypeAndStatus(filterType, filterStatus, filterCategory);
        } else {
            result = applyLocalFilters(itemDao.searchByKeyword(keyword));
        }
        // 解析发布者昵称后交给适配器，供“我发布的/发布者”标签展示
        resolvePublishers(result);
        adapter.submitList(result);

        // 空状态以覆盖层展示，RecyclerView 保持可见以便空列表时也能下拉刷新
        boolean empty = result.isEmpty();
        llEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    /** 对关键词搜索结果叠加类型/状态/类别筛选 */
    private List<Item> applyLocalFilters(List<Item> source) {
        List<Item> filtered = new ArrayList<>();
        for (Item item : source) {
            if (filterType != null && !filterType.equals(item.getType())) {
                continue;
            }
            if (filterStatus != null && !filterStatus.equals(item.getStatus())) {
                continue;
            }
            if (filterCategory != null && !filterCategory.equals(item.getCategory())) {
                continue;
            }
            filtered.add(item);
        }
        return filtered;
    }

    /** 解析每条信息的发布者昵称，供列表卡片展示（本人显示“我发布的”，无需查询） */
    private void resolvePublishers(List<Item> items) {
        long currentUserId = spUtils.getCurrentUserId();
        for (Item item : items) {
            if (item.getUserId() == currentUserId) {
                continue;
            }
            User publisher = userDao.getUserById(item.getUserId());
            item.setPublisherName(publisher != null ? publisher.getNickname() : null);
        }
    }

    @Override
    public void onItemClick(Item item) {
        Intent intent = new Intent(this, ItemDetailActivity.class);
        intent.putExtra(Constants.EXTRA_ITEM_ID, item.getId());
        startActivity(intent);
    }

    /**
     * 长按卡片或点击“更多”：弹快捷菜单。
     * 本人：编辑 / 标记已找回/已招领 / 删除；
     * 非本人：只提供查看详情与联系TA，不显示编辑/删除。
     */
    @Override
    public void onItemLongPress(Item item) {
        List<String> labels = new ArrayList<>();
        final List<Integer> actions = new ArrayList<>();

        if (spUtils.isCurrentUserItem(item)) {
            boolean resolved = Constants.STATUS_RESOLVED.equals(item.getStatus());
            boolean isFound = Constants.TYPE_FOUND.equals(item.getType());

            labels.add(getString(R.string.menu_edit));
            actions.add(ACTION_EDIT);

            if (!resolved) {
                labels.add(getString(isFound
                        ? R.string.detail_mark_found_resolved
                        : R.string.detail_mark_lost_resolved));
                actions.add(ACTION_MARK_RESOLVED);
            }

            labels.add(getString(R.string.menu_delete));
            actions.add(ACTION_DELETE);
        } else {
            labels.add(getString(R.string.menu_view_detail));
            actions.add(ACTION_VIEW_DETAIL);
            labels.add(getString(R.string.detail_btn_contact));
            actions.add(ACTION_CONTACT);
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(item.getTitle())
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    int action = actions.get(which);
                    if (action == ACTION_EDIT) {
                        openEdit(item);
                    } else if (action == ACTION_MARK_RESOLVED) {
                        markResolved(item);
                    } else if (action == ACTION_DELETE) {
                        confirmDelete(item);
                    } else if (action == ACTION_VIEW_DETAIL) {
                        onItemClick(item);
                    } else if (action == ACTION_CONTACT) {
                        showContactDialog(item);
                    }
                })
                .create();
        dialog.show();
    }

    /** 非本人快捷菜单：弹窗显示联系方式 */
    private void showContactDialog(Item item) {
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

    /** 编辑：仅发布者可操作，带 EXTRA_ITEM_ID 跳 EditItemActivity */
    private void openEdit(Item item) {
        if (item == null || !spUtils.isCurrentUserItem(item)) {
            return;
        }
        Intent intent = new Intent(this, EditItemActivity.class);
        intent.putExtra(Constants.EXTRA_ITEM_ID, item.getId());
        startActivity(intent);
    }

    /** 标记已找回 / 已招领：仅发布者可操作，更新数据库并广播刷新 */
    private void markResolved(Item item) {
        if (item == null || !spUtils.isCurrentUserItem(item)
                || Constants.STATUS_RESOLVED.equals(item.getStatus())) {
            return;
        }
        item.setStatus(Constants.STATUS_RESOLVED);
        int rows = itemDao.updateItem(item);
        if (rows > 0) {
            sendDataChanged();
            boolean isFound = Constants.TYPE_FOUND.equals(item.getType());
            Toast.makeText(this,
                    isFound ? R.string.detail_marked_found : R.string.detail_marked_lost,
                    Toast.LENGTH_SHORT).show();
        }
    }

    /** 删除确认：仅发布者可操作，确认后删除并发送数据变更广播，取消不删 */
    private void confirmDelete(Item item) {
        if (item == null || !spUtils.isCurrentUserItem(item)) {
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setMessage(R.string.delete_confirm_message)
                .setNegativeButton(R.string.delete_confirm_cancel, null)
                .setPositiveButton(R.string.delete_confirm_ok, (d, which) -> {
                    itemDao.deleteItem(item.getId());
                    Toast.makeText(this, R.string.delete_success, Toast.LENGTH_SHORT).show();
                    sendDataChanged();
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
        Intent changed = new Intent(Constants.ACTION_DATA_CHANGED);
        changed.setPackage(getPackageName());
        sendBroadcast(changed);
    }
}
