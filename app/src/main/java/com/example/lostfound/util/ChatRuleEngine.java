package com.example.lostfound.util;

import com.example.lostfound.dao.ItemDao;
import com.example.lostfound.model.Item;

import java.util.List;

/**
 * 失物招领小助手本地规则引擎：不联网、不接第三方 API，
 * 基于 contains 关键字匹配意图，搜索类问题联动 ItemDao.searchByKeyword。
 */
public class ChatRuleEngine {

    /** 欢迎语 / 引导语 */
    public static final String WELCOME =
            "你好呀！我是失物招领小助手～可以问我：怎么发布、怎么搜索、怎么联系、怎么标记已找回。";

    private static final String GUIDE_TIPS = "可以问我：怎么发布、怎么搜索、怎么联系、怎么标记已找回。";
    private static final String SEARCH_GUIDE =
            "也可以在列表页顶部搜索框输入关键词，按标题/描述搜索，并用类型、类别、状态筛选。";

    /** 关键词提取时剔除的口语与指令词（长词在前） */
    private static final String[] STOP_WORDS = {
            "怎么", "请问", "帮我", "我想", "想找", "搜索", "搜一下",
            "查询", "查一下", "找东西", "找一下", "有没有", "一下",
            "我的", "丢失", "丢了", "捡到", "信息", "吗", "呢", "呀", "啊",
            "的", "找", "搜", "查", "？", "?", "。", ".", "，", ",", "！", "!", " "
    };

    private final ItemDao itemDao;

    public ChatRuleEngine(ItemDao itemDao) {
        this.itemDao = itemDao;
    }

    /** 根据用户输入生成规则回复 */
    public String reply(String input) {
        if (input == null) {
            return GUIDE_TIPS;
        }
        String text = input.trim();
        if (text.isEmpty()) {
            return GUIDE_TIPS;
        }

        // 1. 发布指引
        if (text.contains("发布")) {
            return "点击主界面发布按钮，填写类型、类别、标题、描述、地点和联系方式后保存。";
        }

        // 2. 搜索 / 找东西 / 查询 / 有没有：联动 ItemDao 搜索
        if (text.contains("搜索") || text.contains("找东西")
                || text.contains("查询") || text.contains("有没有")) {
            return searchReply(text);
        }

        // 3. 联系方式
        if (text.contains("联系")) {
            return "进入详情页点击‘联系TA’，会显示发布者联系方式。";
        }

        // 4. 标记已找回 / 招领 / 认领
        if (text.contains("找回") || text.contains("招领") || text.contains("认领")) {
            return "在详情页或长按卡片，选择‘标记已找回/已招领’。";
        }

        // 5. 问候
        if (text.contains("你好") || text.contains("嗨") || text.contains("在吗")) {
            return WELCOME;
        }

        // 6. 无法识别
        return GUIDE_TIPS;
    }

    /** 搜索类问题：提取关键词查询数据库，最多展示前 3 条 */
    private String searchReply(String input) {
        String keyword = extractKeyword(input);
        if (keyword.isEmpty()) {
            return "告诉我你想找什么关键词吧，比如“有没有蓝牙耳机”。\n" + SEARCH_GUIDE;
        }

        List<Item> result = itemDao.searchByKeyword(keyword);
        if (result == null || result.isEmpty()) {
            return "暂时没有找到匹配信息，可以换个关键词试试。\n" + SEARCH_GUIDE;
        }

        int count = Math.min(3, result.size());
        StringBuilder sb = new StringBuilder();
        sb.append("为你找到 ").append(result.size()).append(" 条相关信息：\n");
        for (int i = 0; i < count; i++) {
            Item item = result.get(i);
            String typeText = Constants.TYPE_FOUND.equals(item.getType()) ? "招领" : "寻物";
            String statusText = Constants.STATUS_RESOLVED.equals(item.getStatus()) ? "已找回" : "待认领";
            sb.append(i + 1).append(". ")
                    .append(safe(item.getTitle())).append("｜")
                    .append(typeText).append("｜")
                    .append(safe(item.getLocation())).append("｜")
                    .append(statusText).append("\n");
        }
        sb.append(SEARCH_GUIDE);
        return sb.toString().trim();
    }

    /** 从用户输入中剔除口语/指令词，提取搜索关键词 */
    private String extractKeyword(String input) {
        String keyword = input;
        for (String word : STOP_WORDS) {
            keyword = keyword.replace(word, "");
        }
        return keyword.trim();
    }

    private String safe(String value) {
        if (value == null || value.trim().isEmpty()) {
            return "—";
        }
        return value.trim();
    }
}
