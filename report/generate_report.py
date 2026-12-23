# -*- coding: utf-8 -*-
"""
《移动应用开发技术》期末项目实验报告生成脚本
- 首次运行：生成含紧凑截图占位框的可编辑 .docx，并生成截图清单与自检待办。
- 截图到位后：把图片放入 screenshots/，重新运行脚本即可自动替换占位并嵌入图片。
- 排版：全部 Style 集中定义在 configure_styles()，正文/标题/图注/代码/表格/页脚统一引用；
  图片按宽高双上限等比缩放、keep_with_next 绑定图注、无多余空段与分页符；
  生成前显式设置 w:eastAsia / docDefaults / theme，生成后运行 self_check_and_fix() 自检修复。
依赖：python-docx（1.2.0）、lxml
"""

import re
from pathlib import Path
from datetime import datetime
from typing import Dict, List, Tuple

from lxml import etree
from docx import Document
from docx.enum.section import WD_SECTION
from docx.enum.style import WD_STYLE_TYPE
from docx.enum.table import WD_TABLE_ALIGNMENT, WD_ALIGN_VERTICAL
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_BREAK
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor

# ==================== 需要你替换的占位信息 ====================
FILE_STUDENT_ID = "学号"          # 文件名前缀用，如 202312345678
FILE_STUDENT_NAME = "姓名"        # 文件名前缀用，如 张三
DEV_NAME = "你的姓名"             # 报告正文开发者姓名占位
DEV_ID = "你的学号"               # 报告正文学号占位

SCHOOL = "河南财经政法大学"
PROJECT = "校园失物招领站"
TOPIC = "选题4「校园失物/招领助手」"
COURSE = "移动应用开发技术"

# ==================== 路径 ====================
REPORT_DIR = Path(__file__).resolve().parent
ROOT = REPORT_DIR.parent
SCREENSHOT_DIR = ROOT / "screenshots"
JAVA_ROOT = ROOT / "app" / "src" / "main" / "java" / "com" / "example" / "lostfound"
OUTPUT_DOCX = REPORT_DIR / f"{FILE_STUDENT_ID}_{FILE_STUDENT_NAME}_实验报告.docx"
CHECKLIST_MD = REPORT_DIR / "截图拍摄清单.md"
TODO_MD = REPORT_DIR / "报告自检与待办.md"

SCREENSHOT_DIR.mkdir(parents=True, exist_ok=True)

# ==================== 统一排版参数（所有样式由此集中生成） ====================
# 页面 A4：21.0 x 29.7 cm；上下 2.54 cm、左右 2.9 cm → 版心 15.2 x 24.62 cm
PAGE_WIDTH_CM = 21.0
PAGE_HEIGHT_CM = 29.7
MARGIN_TOP_BOTTOM_CM = 2.54
MARGIN_LEFT_RIGHT_CM = 2.9
CONTENT_WIDTH_CM = PAGE_WIDTH_CM - 2 * MARGIN_LEFT_RIGHT_CM  # 15.2 cm

FONT_CN_BODY = "宋体"
FONT_CN_HEAD = "黑体"
FONT_EN = "Times New Roman"
FONT_MONO = "Consolas"

BODY_SIZE_PT = 12.0          # 小四
BODY_LINE_PT = 22.0          # 固定行距 22pt（等效 1.5 倍左右）
TABLE_SIZE_PT = 10.5         # 五号
CAPTION_SIZE_PT = 10.5       # 五号
CODE_SIZE_PT = 9.5           # 等宽 9.5pt
CODE_LINE_PT = 13.0          # 固定行距 13pt
FOOTER_SIZE_PT = 9.0         # 小五

# 图片：宽度 ≤ 版心 89%（13.5cm），高度 ≤ 15.5cm
# 手机竖屏截图 1080x2400 宽高比 2.222，仅按 13.5cm 宽会达到 30cm 高并撑出空白页，
# 因此采用「宽高双上限、等比缩放」：横图按宽度控制，竖图按高度控制，绝不独占整页。
MAX_IMAGE_WIDTH_CM = 13.5
MAX_IMAGE_HEIGHT_CM = 15.5

# ==================== 截图清单（编号连续 01~29） ====================
# fields: num, short_name(文件名页面名), title, page, steps, proof, applicable(bool)
SCREENSHOTS: List[Dict] = [
    dict(num=1, short="登录页", title="登录页",
         page="LoginActivity（应用启动页）",
         steps="清除应用数据后启动 App，等待登录页完全显示（不输入内容）。",
         proof="第一次打开进入登录页，页面含应用名、账号/密码输入框、登录按钮、注册切换与初始账号提示，说明登录为唯一启动入口且未登录不能进入业务页。",
         applicable=True),
    dict(num=2, short="注册校验", title="注册页或校验错误",
         page="LoginActivity 注册模式",
         steps="点击顶部“注册”页签，保持账号/密码为空直接点“注册并登录”，或输入两次不一致密码，截取错误提示状态；也可截注册表单填写完整的画面。",
         proof="注册模式展示确认密码、昵称、联系方式字段，且 TextInputLayout 对空值/密码不一致给出清晰错误提示，拦截非法提交。",
         applicable=True),
    dict(num=3, short="登录后主界面", title="登录成功 / 重启免登录后的主界面",
         page="LoginActivity → MainActivity",
         steps="使用初始账号 xiaohuang / 123456 登录；登录成功后截图。随后杀掉进程重新打开 App，确认直接进入主界面，可再截一张重启后画面。",
         proof="登录成功写入 SharedPreferences 会话并跳转主界面；重启后 LoginActivity 检测 isLoggedIn() 直接进入主界面，会话持久化生效。",
         applicable=True),
    dict(num=4, short="主界面浅色", title="主界面浅色主题（整体信息层级）",
         page="MainActivity（浅色模式）",
         steps="登录小黄同学，浅色主题下停留在首页顶部，截取问候卡统计、搜索胶囊、寻物/招领入口、“我的发布/小助手”快捷入口、最近浏览、最新信息与底部导航。",
         proof="首页在浅色主题下的完整信息层级：黄色渐变问候卡与统计、去重后的两个快捷入口、真实数据展示和底部导航。",
         applicable=True),
    dict(num=5, short="首页最新信息照片", title="首页最新信息三张种子照片展示",
         page="MainActivity 首页向下滚动",
         steps="在首页向下滑动到“最新信息”区域，使“捡到一串钥匙”“捡到一张校园卡”“丢失《数据结构》课本”三条记录同时可见。",
         proof="三张种子物品照片已从 assets 复制到应用内部目录并回填 photo_path：钥匙、校园卡、课本显示真实圆角缩略图，未配图记录回退类别占位图，小助手横幅与“+ 发布”均不遮挡卡片。",
         applicable=True),
    dict(num=6, short="列表页", title="列表页有数据（缩略图、标签、我发布的）",
         page="ItemListActivity",
         steps="从首页点击“查看全部”或底部导航“列表”，截取列表页顶部及前几条卡片。",
         proof="列表页展示真实数据库记录：左侧圆角缩略图、寻物/招领与状态胶囊、标题/描述/地点/时间/发布者，本人记录带“我发布的”标识，顶部返回栏与筛选 Chip 完整显示。",
         applicable=True),
    dict(num=7, short="搜索筛选", title="搜索或筛选结果",
         page="ItemListActivity",
         steps="在搜索框输入“耳机”或点击类型 Chip“招领”/类别 Chip“证件”，截取筛选后的结果列表。",
         proof="关键词 LIKE 查询（标题/描述）与类型/状态/类别组合筛选正确返回匹配记录，选中筛选 Chip 呈黄色高亮。",
         applicable=True),
    dict(num=8, short="列表空状态", title="列表空状态",
         page="ItemListActivity",
         steps="搜索一个不存在的关键词（如“asdfgh”），截取空状态视图。",
         proof="查询结果为空时显示居中空状态说明“没有找到相关信息，换个关键词试试”，列表区域仍保持可操作/可下拉刷新。",
         applicable=True),
    dict(num=9, short="新增校验", title="新增页必填校验错误",
         page="EditItemActivity（新增模式）",
         steps="点击首页“+ 发布”进入发布页，清空或保持标题/描述/地点/联系方式为空，直接点击“保存”。",
         proof="表单必填校验生效：标题/描述/地点/联系方式为空时输入框显示错误提示并阻止保存，类型/类别/状态 Chip 选中态清晰。",
         applicable=True),
    dict(num=10, short="新增照片预览", title="新增页选择照片预览",
         page="EditItemActivity 照片上传区",
         steps="在新增页点击“＋ 添加照片”，通过系统图片选择器选择一张物品图片，等待压缩完成显示圆角预览与“更换照片/移除照片”按钮后截图。",
         proof="系统图片选择器（GetContent）无需危险权限，选图后在后台采样压缩保存到 filesDir/item_photos，并在编辑页即时回显预览。",
         applicable=True),
    dict(num=11, short="新增成功", title="新增成功返回列表首行",
         page="EditItemActivity → ItemListActivity",
         steps="补全标题、描述、地点、联系方式后保存，返回上一页并进入列表页，确认新建记录出现在列表首行后截图。",
         proof="新增走 ItemDao.insertItem，userId 取当前登录用户；保存后发送 ACTION_DATA_CHANGED 广播并回传 EXTRA_ITEM_ID，列表自动刷新显示新记录及封面缩略图。",
         applicable=True),
    dict(num=12, short="详情页", title="详情页大图与信息",
         page="ItemDetailActivity",
         steps="在列表或首页点击“捡到一串钥匙”进入详情页，截取顶部大图、标题、标签、描述、地点、时间、联系方式、发布者与按钮区。",
         proof="详情页按 EXTRA_ITEM_ID 查询并记录最近浏览；顶部显示约 200dp 圆角大图与类别 emoji，信息卡片分组展示完整字段。",
         applicable=True),
    dict(num=13, short="大图预览", title="详情页点击放大预览",
         page="ItemDetailActivity 图片预览 Dialog",
         steps="在详情页点击顶部大图，弹出黑色全屏大图预览后截图（点击任意处关闭）。",
         proof="showPhotoPreview() 按 1440px 采样解码并通过全屏 Dialog 展示大图，验证大图预览功能可用且避免 OOM。",
         applicable=True),
    dict(num=14, short="编辑回显", title="编辑页回显与保存回传",
         page="EditItemActivity（编辑模式）",
         steps="以 xiaohuang 登录，从本人记录（如“遗失一副蓝牙耳机”或新建记录）进入编辑页，确认标题/类型锁定/类别/描述/照片回显；修改标题或描述后保存，返回详情或列表截图。",
         proof="编辑模式回填原数据与原照片，类型锁定为原类型不可互改；保存走 ItemDao.updateItem，发送广播并通过 setResult(RESULT_OK) 回传 EXTRA_ITEM_ID，详情页/列表同步更新。",
         applicable=True),
    dict(num=15, short="非本人只读", title="非本人记录只读提示",
         page="ItemDetailActivity（林同学记录）",
         steps="以 xiaohuang 登录，打开林同学发布的“捡到一张校园卡”详情页，截取底部按钮区。",
         proof="非本人记录隐藏编辑/删除/状态切换按钮，仅保留“联系TA”，并显示“仅发布者可编辑或删除”提示，验证权限判断按当前登录 userId 生效。",
         applicable=True),
    dict(num=16, short="删除确认", title="删除确认对话框",
         page="ItemListActivity / ItemDetailActivity",
         steps="以 xiaohuang 登录，对本人一条测试记录点击“更多”或长按选择“删除”（详情页点击删除），弹出确认框后截图，先不要确认（点取消）。",
         proof="删除前弹出 AlertDialog“确定删除这条信息吗？”，取消不删除，说明删除操作具备二次确认保护。",
         applicable=True),
    dict(num=17, short="删除后刷新", title="删除后列表刷新",
         page="ItemListActivity",
         steps="对本人测试记录再次执行删除并确认，返回列表查看该记录消失、统计/列表刷新后截图（建议先新增一条测试记录或先导出备份）。",
         proof="确认删除调用 ItemDao.deleteItem 并发送 ACTION_DATA_CHANGED 广播，列表（及首页统计）自动刷新，被删记录不再出现。",
         applicable=True),
    dict(num=18, short="左滑删除", title="左滑删除背景",
         page="ItemListActivity",
         steps="在列表页对本人卡片向左滑动并保持露出“删除”背景（可松手前用另一设备/模拟器截图，或滑出后截图；松手会弹确认框，点取消即可）。",
         proof="ItemTouchHelper onChildDraw 自绘珊瑚橙删除背景、删除图标与文字；仅本人记录允许删除，松手后进入确认流程。",
         applicable=True),
    dict(num=19, short="长按菜单", title="长按快捷菜单",
         page="ItemListActivity",
         steps="在列表页长按本人卡片（或点击卡片右下“更多”），弹出快捷菜单后截图。",
         proof="长按快捷菜单按发布者身份区分：本人显示编辑、标记已找回/已招领、删除；非本人只显示查看详情/联系TA。",
         applicable=True),
    dict(num=20, short="下拉刷新", title="下拉刷新指示器",
         page="ItemListActivity",
         steps="列表页处于顶部时向下拉动，使 SwipeRefreshLayout 指示器可见后截图，等待刷新完成可截“已刷新”Toast。",
         proof="SwipeRefreshLayout 包裹 RecyclerView，下拉会按当前搜索/筛选条件重新查询 SQLite 并刷新适配器，结束后停止指示器并提示。",
         applicable=True),
    dict(num=21, short="设置页", title="设置页分组",
         page="SettingsActivity",
         steps="从底部导航“设置”进入设置页，截取个人资料卡、外观、偏好、数据备份、退出登录、关于等分组卡片。",
         proof="设置页采用卡片分组：个人资料入口、主题模式、默认发布类型、最近浏览、数据备份、退出登录与关于版权说明均清晰可辨。",
         applicable=True),
    dict(num=22, short="个人资料", title="个人资料页 / 头像上传",
         page="ProfileActivity",
         steps="在设置页点击个人资料卡进入 ProfileActivity，更换本地头像、修改昵称/联系方式并保存后截图（可截选图后的预览与保存后的设置页个人卡）。",
         proof="ProfileActivity 支持本地头像选择与圆形预览，保存时写入 SpUtils 昵称/联系方式/头像路径并同步 user 表当前用户，设置页与首页 onResume 刷新头像与昵称。",
         applicable=True),
    dict(num=23, short="深色模式", title="深色模式主界面或列表",
         page="MainActivity / ItemListActivity（深色）",
         steps="在设置页“外观”选择“深色”，立即生效后返回首页或列表页截图。",
         proof="深色模式下背景 #121212、卡片 #1E1E1E、主色 #FFC83D、文字 #F5F0E1/#BDB7A8 正常生效，卡片/标签/图片无白底白字或黑底黑字。",
         applicable=True),
    dict(num=24, short="主题重启保持", title="主题切换与重启保持",
         page="SettingsActivity → 杀进程重启",
         steps="在设置页选择“深色”（或“浅色”），杀掉应用进程后重新打开 App，确认主题仍保持并截图设置页/首页。",
         proof="主题模式统一通过 Constants.SP_THEME_MODE（sp_theme_mode）持久化，LostFoundApp 启动时读取并调用 AppCompatDelegate.setDefaultNightMode，重启后主题保持。",
         applicable=True),
    dict(num=25, short="导出备份", title="导出备份成功",
         page="SettingsActivity 数据备份",
         steps="点击“导出备份”，截取导出成功 Toast（显示 lostfound_backup_yyyyMMdd_HHmmss.json）以及“最近备份”文件名/时间更新后的画面。",
         proof="BackupManager 将 user/item 两表（含 account/password_hash/photo_path）导出到应用专属外部 Documents 目录，不申请存储权限，最近备份信息刷新。",
         applicable=True),
    dict(num=26, short="导入备份", title="导入备份确认 / 导入成功",
         page="SettingsActivity 数据备份",
         steps="点击“导入备份”，先截取“导入将覆盖当前数据，确定继续吗？”确认弹窗；确认后截取“导入成功，共导入X条”与最近备份信息。",
         proof="导入前有二次确认；确认后在事务中先删 item 再删 user、按原 id 先导 user 再导 item 并处理外键回退，成功后发送 ACTION_DATA_CHANGED 广播，失败有明确 Toast 且不崩溃。",
         applicable=True),
    dict(num=27, short="提醒Service不适用", title="待认领提醒 Service（不适用）",
         page="无（当前工程未实现 Service）",
         steps="无需拍摄。当前工程没有 Service 子类，AndroidManifest.xml 中也未注册 ReminderService。",
         proof="不适用：待认领提醒 Service 未实现，本项目综合机制由广播机制 ACTION_DATA_CHANGED 支撑；按指导书“Service 或广播其一正常”不虚报 Service。",
         applicable=False),
    dict(num=28, short="聊天助手", title="ChatActivity 小助手问答",
         page="ChatActivity",
         steps="从首页小助手入口进入，点击快捷问题“怎么发布”或输入“有没有耳机”，截取用户气泡与机器人回复。",
         proof="ChatActivity 使用本地规则 ChatRuleEngine：发布/搜索/联系/找回/问候/兜底均能命中；搜索类问题联动 ItemDao.searchByKeyword 返回前 3 条，记录由 SpUtils 持久化最近 20 条。",
         applicable=True),
    dict(num=29, short="关于版权", title="关于 / 版权说明含姓名学号",
         page="SettingsActivity 关于卡片",
         steps="将 strings.xml 中 settings_about_developer 的占位替换为真实“开发者：姓名 学号：学号”并重新安装后，滚动设置页到底部截取关于卡片。",
         proof="关于卡片展示应用名“校园失物招领站”、版本 1.0、开发者姓名与学号占位/真实信息及版权说明，满足“版权说明含姓名学号”的要求。",
         applicable=True),
]

# ==================== 代码摘录清单（由脚本从真实源码抽取并校验 ≤30 行） ====================
SNIPPETS: List[Dict] = [
    dict(title="数据库建表 DDL（user 与 item 表、外键关系）",
         rel="db/DbHelper.java", cls="DbHelper", method="CREATE_TABLE_USER / CREATE_TABLE_ITEM",
         start=25, end=47, first="private static final String CREATE_TABLE_USER",
         desc="定义 user 表与 item 表完整字段、主键自增与 user_id 外键；photo_path 与 account/password_hash 均已包含。",
         shots="表 4-1、表 4-2；配合截图 03、11"),
    dict(title="数据库增量升级 onUpgrade（1→2→3→4，不删表）",
         rel="db/DbHelper.java", cls="DbHelper", method="onUpgrade",
         start=99, end=117, first="public void onUpgrade",
         desc="按版本逐级迁移：补齐权限演示种子数据、item 表 ALTER 增加 photo_path、user 表 ALTER 增加 account/password_hash 并补默认凭据。",
         shots="截图 03、12（旧库升级后仍可正常展示）"),
    dict(title="种子照片复制与 photo_path 回填",
         rel="db/DbHelper.java", cls="DbHelper", method="ensureSeedPhotos",
         start=146, end=174, first="private void ensureSeedPhotos",
         desc="onOpen 时把 assets/seed_photos 复制到 filesDir/seed_photos（已存在不覆盖），仅当种子记录 photo_path 为空时回填，不覆盖用户照片。",
         shots="截图 05、06、12"),
    dict(title="关键词搜索 LIKE 查询",
         rel="dao/ItemDao.java", cls="ItemDao", method="searchByKeyword",
         start=93, end=108, first="/** 关键词搜索",
         desc="标题或描述 LIKE 模糊匹配，按发布时间倒序返回列表；列表页、聊天助手搜索均复用此方法。",
         shots="截图 07、28"),
    dict(title="聚合统计：按状态计数",
         rel="dao/ItemDao.java", cls="ItemDao", method="countByStatus",
         start=161, end=173, first="/** 统计某状态",
         desc="首页“待认领/已找回”统计调用 countByStatus；另有 countByUserId 统计“我发布的”。",
         shots="截图 04、17"),
    dict(title="RecyclerView 卡片绑定与缩略图加载",
         rel="adapter/ItemAdapter.java", cls="ItemAdapter", method="ItemViewHolder.bind（节选）",
         start=123, end=150, first="void bind(Item item)",
         desc="绑定缩略图（ImageUtils.loadListThumbnail，无图回退类别占位图）、标题、描述、地点、时间、联系方式与发布者标签；标签颜色与点击事件见源码 152-170 行。",
         shots="截图 06、07、18"),
    dict(title="广播动态注册/注销（列表页刷新）",
         rel="ItemListActivity.java", cls="ItemListActivity", method="onStart / onStop",
         start=120, end=138, first="protected void onStart",
         desc="onStart 使用 ContextCompat.registerReceiver 以 RECEIVER_NOT_EXPORTED 注册 ACTION_DATA_CHANGED 并加载列表；onStop 注销，避免泄漏。",
         shots="截图 11、17、19"),
    dict(title="删除二次确认 + 数据库删除 + 广播",
         rel="ItemListActivity.java", cls="ItemListActivity", method="confirmDelete",
         start=558, end=576, first="private void confirmDelete",
         desc="仅发布者可删除；AlertDialog 确认后 deleteItem、Toast、发送 ACTION_DATA_CHANGED，取消不删。",
         shots="截图 16、17"),
    dict(title="首页入口类型锁定（寻物/招领、编辑锁原类型）",
         rel="EditItemActivity.java", cls="EditItemActivity", method="initMode（节选）",
         start=219, end=241, first="String presetType = getIntent().getStringExtra",
         desc="首页寻物/招领入口传 EXTRA_PRESET_TYPE 与 EXTRA_TYPE_LOCKED=true 时锁定类型；通用发布入口读取 SpUtils 默认类型并允许切换；编辑模式在 199-214 行校验发布者并锁定原类型。",
         shots="截图 09、10、11、14"),
    dict(title="新增/编辑保存：类型锁定、照片路径、回传与广播",
         rel="EditItemActivity.java", cls="EditItemActivity", method="save（编辑分支节选）",
         start=448, end=476, first="boolean isEdit = existingItem != null;",
         desc="保存前强制使用锁定类型并写入当前 photoPath；编辑走 updateItem 后广播、setResult(RESULT_OK, EXTRA_ITEM_ID) 并 finish；新增分支（480-498 行）以当前登录 userId 走 insertItem 并回传新 id。",
         shots="截图 11、14"),
    dict(title="详情页权限判断与按钮显隐",
         rel="ItemDetailActivity.java", cls="ItemDetailActivity", method="bindItem（权限节选）",
         start=191, end=213, first="// 权限：所有用户可查看详情与联系TA",
         desc="用 SpUtils.isCurrentUserItem 判断是否发布者：非本人隐藏状态按钮与编辑/删除操作行、显示“仅发布者可编辑或删除”提示；状态按钮按类型动态文案并在已解决时禁用。",
         shots="截图 12、15"),
    dict(title="详情页点击大图放大预览",
         rel="ItemDetailActivity.java", cls="ItemDetailActivity", method="showPhotoPreview",
         start=265, end=292, first="private void showPhotoPreview",
         desc="按 1440px 采样解码大图，放入黑色全屏 Dialog 展示，点击任意处关闭；无图或读取失败 Toast 提示不崩溃。",
         shots="截图 12、13"),
    dict(title="登录页启动时检查会话，已登录直接进入主界面",
         rel="LoginActivity.java", cls="LoginActivity", method="onCreate",
         start=53, end=73, first="protected void onCreate",
         desc="应用入口先读取 SpUtils.isLoggedIn()：已登录直接 goMain() 并 finish，不停留登录页；未登录才加载登录/注册布局并处理 Insets。",
         shots="截图 01、03"),
    dict(title="SharedPreferences 登录会话写入/清除/判断",
         rel="util/SpUtils.java", cls="SpUtils", method="setLoggedIn / clearLoggedIn / isLoggedIn",
         start=29, end=56, first="public void setLoggedIn",
         desc="登录成功后写入 sp_logged_in、sp_logged_in_user_id、sp_logged_in_account 并同步 sp_current_user_id；退出时清除会话及旧单值资料缓存，防止切换账号串号。",
         shots="截图 01、03；对应退出登录见截图 21/26 旁证"),
    dict(title="物品照片选择、采样压缩保存（1080px / JPEG）",
         rel="util/ImageUtils.java", cls="ImageUtils", method="savePhotoFromUri（节选）",
         start=81, end=110, first="// 第二步：按采样率解码",
         desc="先 inJustDecodeBounds 计算 inSampleSize（63-79 行），再按采样率解码、最长边缩至 ≤1080（小图不放大）、JPEG 质量 85 写入 filesDir/item_photos/item_<timestamp>.jpg；失败/OOM 返回 null。",
         shots="截图 10、11、12"),
    dict(title="备份导出 JSON（user + item 全字段）",
         rel="util/BackupManager.java", cls="BackupManager", method="exportBackup（节选）",
         start=113, end=135, first="SQLiteDatabase db = dbHelper.getReadableDatabase();",
         desc="读取 user/item 两表生成 JSON（含 export_time/users/items），写入应用专属外部 Documents 目录 lostfound_backup_yyyyMMdd_HHmmss.json。",
         shots="截图 25"),
    dict(title="备份导入：事务、外键顺序与旧备份兼容",
         rel="util/BackupManager.java", cls="BackupManager", method="importFromFile（节选）",
         start=173, end=202, first="SQLiteDatabase db = dbHelper.getWritableDatabase();",
         desc="事务中先删 item 再删 user，再按原 id 插入 user；后续 222-271 行按原 user_id 插入 item（不存在则回退首个用户），photo_path 文件不存在时置空；异常自动回滚并返回明确错误。",
         shots="截图 26"),
    dict(title="本地规则聊天助手问答匹配",
         rel="util/ChatRuleEngine.java", cls="ChatRuleEngine", method="reply",
         start=46, end=74, first="// 1. 发布指引",
         desc="用 contains 关键字依次匹配发布、搜索/找东西/查询/有没有、联系、找回/招领/认领、问候与兜底；搜索类调用 searchReply 联动 ItemDao 返回前 3 条。",
         shots="截图 28"),
    dict(title="EdgeToEdge 状态栏/导航栏 Insets 处理",
         rel="MainActivity.java", cls="MainActivity", method="applyWindowInsets",
         start=79, end=88, first="/** 用 WindowInsets 处理状态栏与导航栏遮挡 */",
         desc="通过 WindowInsetsCompat.Type.systemBars() 给滚动区顶部加状态栏 padding、给底部导航加导航栏 padding；其它页面同样处理，避免标题/返回栏被状态栏裁切。",
         shots="截图 04、06、21（各页顶部状态栏与底部导航）"),
    dict(title="退出登录：清除会话并清空返回栈",
         rel="SettingsActivity.java", cls="SettingsActivity", method="logout",
         start=272, end=280, first="/** 清除会话并清空返回栈跳转登录页",
         desc="AlertDialog 确认后 clearLoggedIn()，以 FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK 跳 LoginActivity 并 finish，返回键无法回到业务页。",
         shots="截图 21（退出登录入口与确认框）；可补截退出后登录页"),
]


def extract_code(spec: Dict) -> List[str]:
    path = JAVA_ROOT / spec["rel"]
    lines = path.read_text(encoding="utf-8").splitlines()
    start, end = spec["start"], spec["end"]
    if start < 1 or end > len(lines) or start > end:
        raise RuntimeError(f"代码行范围越界：{spec['rel']} {start}-{end}，文件共 {len(lines)} 行")
    chunk = lines[start - 1:end]
    if spec["first"] not in chunk[0]:
        raise RuntimeError(
            f"代码首行校验失败：{spec['rel']} 第 {start} 行为 {chunk[0]!r}，期望包含 {spec['first']!r}")
    if len(chunk) > 30:
        raise RuntimeError(f"代码段超过 30 行：{spec['rel']} {spec['method']} 共 {len(chunk)} 行")
    return chunk


# ==================== docx 统一 Style 定义与辅助函数 ====================
# 设计原则：
# 1) 所有字号、行距、段间距、缩进、字体均在 configure_styles() 中集中定义；
# 2) 正文/标题/图注/代码/表格/页脚全部引用对应 style，禁止逐处临时设字号；
# 3) run 仅设置 rFonts 与加粗/颜色，字号一律继承 style；
# 4) 显式写入 w:ascii / w:hAnsi / w:eastAsia / w:cs，并修正 docDefaults 与 theme，
#    避免 WPS / Word 回退字体或提示“缺失字体”。

def _get_or_add_rfonts(rpr):
    rfonts = rpr.find(qn("w:rFonts"))
    if rfonts is None:
        rfonts = OxmlElement("w:rFonts")
        rpr.insert(0, rfonts)
    return rfonts


def _clear_theme_font_attrs(rfonts):
    for attr in ("asciiTheme", "hAnsiTheme", "eastAsiaTheme", "cstheme"):
        key = qn(f"w:{attr}")
        if key in rfonts.attrib:
            del rfonts.attrib[key]


def set_style_font(style, cn: str, en: str, size: float, bold=False, color=None):
    """为 Style 统一设置中英文字体与字号（显式写 w:eastAsia，杜绝字体回退）。"""
    style.font.name = en
    style.font.size = Pt(size)
    style.font.bold = bold
    if color is not None:
        style.font.color.rgb = color
    rpr = style.element.get_or_add_rPr()
    rfonts = _get_or_add_rfonts(rpr)
    _clear_theme_font_attrs(rfonts)
    rfonts.set(qn("w:ascii"), en)
    rfonts.set(qn("w:hAnsi"), en)
    rfonts.set(qn("w:eastAsia"), cn)
    rfonts.set(qn("w:cs"), en if en == FONT_MONO else FONT_EN)


def set_run_font(run, name=None, bold=None, color=None, mono=False, size=None):
    """仅显式设置 run 的字体族/加粗/颜色；size 参数保留兼容但忽略，字号由 style 决定。"""
    if mono or name is not None:
        rpr = run._element.get_or_add_rPr()
        rfonts = _get_or_add_rfonts(rpr)
        _clear_theme_font_attrs(rfonts)
        if mono:
            rfonts.set(qn("w:ascii"), FONT_MONO)
            rfonts.set(qn("w:hAnsi"), FONT_MONO)
            rfonts.set(qn("w:eastAsia"), FONT_CN_BODY)
            rfonts.set(qn("w:cs"), FONT_MONO)
        else:
            rfonts.set(qn("w:ascii"), FONT_EN)
            rfonts.set(qn("w:hAnsi"), FONT_EN)
            rfonts.set(qn("w:eastAsia"), name)
            rfonts.set(qn("w:cs"), FONT_EN)
    if bold is not None:
        run.bold = bold
    if color is not None:
        run.font.color.rgb = color


def set_style_paragraph(style, before=0, after=0, line_pt=None, align=WD_ALIGN_PARAGRAPH.LEFT,
                        chars=0, left_cm=0.0, keep_with_next=False, keep_together=False,
                        shading=None):
    pf = style.paragraph_format
    pf.space_before = Pt(before)
    pf.space_after = Pt(after)
    pf.alignment = align
    if line_pt is not None:
        pf.line_spacing = Pt(line_pt)   # 固定行距，避免不同渲染器行距飘移
    else:
        pf.line_spacing = 1.0
    pf.left_indent = Cm(left_cm)
    pf.first_line_indent = Pt(BODY_SIZE_PT * chars) if chars else Pt(0)
    ppr = style.element.get_or_add_pPr()
    ind = ppr.find(qn("w:ind"))
    if ind is None:
        ind = OxmlElement("w:ind")
        ppr.append(ind)
    if chars:
        ind.set(qn("w:firstLineChars"), str(int(chars * 100)))
    else:
        # 显式写 0，覆盖继承自 Normal 的 firstLineChars="200"
        ind.set(qn("w:firstLineChars"), "0")
    pf.keep_with_next = keep_with_next
    pf.keep_together = keep_together
    if shading:
        shd = ppr.find(qn("w:shd"))
        if shd is None:
            shd = OxmlElement("w:shd")
            ppr.append(shd)
        shd.set(qn("w:val"), "clear")
        shd.set(qn("w:color"), "auto")
        shd.set(qn("w:fill"), shading)


def get_style(doc: Document, name: str):
    if name in doc.styles:
        return doc.styles[name]
    return doc.styles.add_style(name, WD_STYLE_TYPE.PARAGRAPH)


def configure_styles(doc: Document):
    """集中定义报告用到的全部 Style，后续所有 add_paragraph/add_table/add_picture 只引用这里的样式。"""
    # 1) 修正 docDefaults：去掉 minorHAnsi / minorEastAsia 主题字体引用，显式指定中英文字体
    styles_el = doc.styles.element
    doc_defaults = styles_el.find(qn("w:docDefaults"))
    if doc_defaults is not None:
        rpr_default = doc_defaults.find(qn("w:rPrDefault"))
        if rpr_default is not None:
            rpr = rpr_default.find(qn("w:rPr"))
            if rpr is not None:
                rfonts = _get_or_add_rfonts(rpr)
                _clear_theme_font_attrs(rfonts)
                rfonts.set(qn("w:ascii"), FONT_EN)
                rfonts.set(qn("w:hAnsi"), FONT_EN)
                rfonts.set(qn("w:eastAsia"), FONT_CN_BODY)
                rfonts.set(qn("w:cs"), FONT_EN)
                lang = rpr.find(qn("w:lang"))
                if lang is not None:
                    lang.set(qn("w:eastAsia"), "zh-CN")
                sz = rpr.find(qn("w:sz"))
                if sz is not None:
                    sz.set(qn("w:val"), str(int(BODY_SIZE_PT * 2)))
        ppr_default = doc_defaults.find(qn("w:pPrDefault"))
        if ppr_default is not None:
            ppr = ppr_default.find(qn("w:pPr"))
            if ppr is not None:
                spacing = ppr.find(qn("w:spacing"))
                if spacing is not None:
                    spacing.set(qn("w:after"), "80")
                    spacing.set(qn("w:line"), str(int(BODY_LINE_PT * 20)))
                    spacing.set(qn("w:lineRule"), "exact")

    # 2) 正文：宋体 + Times New Roman，小四 12pt，固定 22pt 行距，首行缩进 2 字符，段前 0 / 段后 4pt
    normal = doc.styles["Normal"]
    set_style_font(normal, FONT_CN_BODY, FONT_EN, BODY_SIZE_PT)
    set_style_paragraph(normal, before=0, after=4, line_pt=BODY_LINE_PT, chars=2)

    # 3) 三级标题：统一黑体 + Times New Roman，全部左对齐，keep_with_next 保证标题紧跟正文
    for name, size, before, after in (
        ("Heading 1", 16.0, 12, 6),   # 一级：实验名称 / ①~⑨
        ("Heading 2", 14.0, 10, 4),   # 二级：2.1 / 6.1 等
        ("Heading 3", 12.0, 6, 3),    # 三级：5.18 / 截图 24 等
    ):
        st = doc.styles[name]
        set_style_font(st, FONT_CN_HEAD, FONT_EN, size, bold=True, color=RGBColor(0x1A, 0x1A, 0x1A))
        set_style_paragraph(st, before=before, after=after, line_pt=size + 8,
                            align=WD_ALIGN_PARAGRAPH.LEFT, keep_with_next=True, keep_together=True)

    # 4) 表题 / 图注：五号 10.5pt 宋体居中，段前 3pt、段后 8pt
    #    Caption 用于表题（保持与下方表格同页）；FigureCaption 用于图注（与上方图片同页）
    caption = get_style(doc, "Caption")
    caption.base_style = normal
    # 内置 Caption 自带蓝色 themeColor=accent1，必须显式覆盖为黑色，否则图注/表题显示为蓝色
    set_style_font(caption, FONT_CN_BODY, FONT_EN, CAPTION_SIZE_PT, bold=False,
                   color=RGBColor(0x1A, 0x1A, 0x1A))
    set_style_paragraph(caption, before=3, after=8, line_pt=16,
                        align=WD_ALIGN_PARAGRAPH.CENTER, keep_with_next=True, keep_together=True)

    fig_cap = get_style(doc, "FigureCaption")
    fig_cap.base_style = caption
    set_style_font(fig_cap, FONT_CN_BODY, FONT_EN, CAPTION_SIZE_PT,
                   color=RGBColor(0x1A, 0x1A, 0x1A))
    set_style_paragraph(fig_cap, before=3, after=8, line_pt=16,
                        align=WD_ALIGN_PARAGRAPH.CENTER, keep_with_next=False, keep_together=True)

    # 5) 代码块相关：文件/类/方法标签 + 等宽代码 + 代码说明
    code_label = get_style(doc, "CodeLabel")
    code_label.base_style = normal
    set_style_font(code_label, FONT_CN_BODY, FONT_EN, TABLE_SIZE_PT, bold=True)
    set_style_paragraph(code_label, before=6, after=2, line_pt=16,
                        keep_with_next=True, keep_together=True)

    code_block = get_style(doc, "CodeBlock")
    code_block.base_style = normal
    set_style_font(code_block, FONT_CN_BODY, FONT_MONO, CODE_SIZE_PT)
    set_style_paragraph(code_block, before=4, after=6, line_pt=CODE_LINE_PT, left_cm=0.2,
                        keep_with_next=False, keep_together=True, shading="F7F7F7")

    code_note = get_style(doc, "CodeNote")
    code_note.base_style = normal
    set_style_font(code_note, FONT_CN_BODY, FONT_EN, TABLE_SIZE_PT, color=RGBColor(0x44, 0x44, 0x44))
    set_style_paragraph(code_note, before=2, after=6, line_pt=16, keep_together=True)

    # 6) 截图说明、图片段、占位框
    fig_info = get_style(doc, "FigureInfo")
    fig_info.base_style = normal
    set_style_font(fig_info, FONT_CN_BODY, FONT_EN, TABLE_SIZE_PT, color=RGBColor(0x55, 0x55, 0x55))
    set_style_paragraph(fig_info, before=0, after=2, line_pt=16, keep_with_next=True, keep_together=True)

    fig_img = get_style(doc, "FigureImage")
    fig_img.base_style = normal
    set_style_font(fig_img, FONT_CN_BODY, FONT_EN, TABLE_SIZE_PT)
    # 关键：图片所在段落禁止固定行距（w:lineRule="exact" 会把内嵌图片裁成一条细线）
    # 必须用单倍/自动行距，让行高随图片实际高度自适应
    set_style_paragraph(fig_img, before=2, after=0, line_pt=None,
                        align=WD_ALIGN_PARAGRAPH.CENTER, keep_with_next=True, keep_together=True)

    ph_title = get_style(doc, "PlaceholderTitle")
    ph_title.base_style = normal
    set_style_font(ph_title, FONT_CN_BODY, FONT_EN, TABLE_SIZE_PT, bold=True,
                   color=RGBColor(0x8A, 0x5A, 0x00))
    set_style_paragraph(ph_title, before=0, after=2, line_pt=16, keep_together=True)

    ph_text = get_style(doc, "PlaceholderText")
    ph_text.base_style = normal
    set_style_font(ph_text, FONT_CN_BODY, FONT_EN, TABLE_SIZE_PT, color=RGBColor(0x55, 0x55, 0x55))
    set_style_paragraph(ph_text, before=0, after=2, line_pt=16, keep_together=True)

    # 7) 表格文字 / 表头：五号 10.5pt 宋体，单倍行距，段前段后 0
    tbl_text = get_style(doc, "TableText")
    tbl_text.base_style = normal
    set_style_font(tbl_text, FONT_CN_BODY, FONT_EN, TABLE_SIZE_PT)
    set_style_paragraph(tbl_text, before=0, after=0, line_pt=14,
                        align=WD_ALIGN_PARAGRAPH.LEFT, keep_together=True)

    tbl_head = get_style(doc, "TableHeader")
    tbl_head.base_style = tbl_text
    set_style_font(tbl_head, FONT_CN_BODY, FONT_EN, TABLE_SIZE_PT, bold=True)
    set_style_paragraph(tbl_head, before=0, after=0, line_pt=14,
                        align=WD_ALIGN_PARAGRAPH.CENTER, keep_together=True)

    # 8) 列表：统一项目符号，不使用手动“·”
    bullet = doc.styles["List Bullet"]
    set_style_font(bullet, FONT_CN_BODY, FONT_EN, BODY_SIZE_PT)
    set_style_paragraph(bullet, before=0, after=3, line_pt=BODY_LINE_PT, left_cm=0.85)

    # 9) 页眉页脚：小五 9pt 居中
    footer = doc.styles["Footer"]
    set_style_font(footer, FONT_CN_BODY, FONT_EN, FOOTER_SIZE_PT, color=RGBColor(0x66, 0x66, 0x66))
    set_style_paragraph(footer, before=0, after=0, line_pt=14, align=WD_ALIGN_PARAGRAPH.CENTER)
    header = doc.styles["Header"]
    set_style_font(header, FONT_CN_BODY, FONT_EN, FOOTER_SIZE_PT)
    set_style_paragraph(header, before=0, after=0, line_pt=14, align=WD_ALIGN_PARAGRAPH.CENTER)

    # 10) 封面专用样式（字号仍在 Style 中定义，不逐处临时设置）
    for name, cn, size, before, after, color in (
        ("CoverTitle", FONT_CN_HEAD, 22.0, 36, 12, RGBColor(0x1A, 0x1A, 0x1A)),
        ("CoverSubtitle", FONT_CN_HEAD, 18.0, 6, 12, RGBColor(0x1A, 0x1A, 0x1A)),
        ("CoverTopic", FONT_CN_HEAD, 16.0, 28, 8, RGBColor(0xB0, 0x76, 0x08)),
        ("CoverNote", FONT_CN_BODY, 11.5, 4, 16, RGBColor(0x55, 0x55, 0x55)),
        ("CoverTableLabel", FONT_CN_BODY, 11.0, 0, 0, None),
        ("CoverTableValue", FONT_CN_BODY, 11.0, 0, 0, None),
        ("CoverWarning", FONT_CN_BODY, 9.5, 16, 0, RGBColor(0xB0, 0x4A, 0x2A)),
    ):
        st = get_style(doc, name)
        st.base_style = normal
        set_style_font(st, cn, FONT_EN, size,
                       bold=name in ("CoverTitle", "CoverSubtitle", "CoverTopic", "CoverTableLabel", "CoverWarning"),
                       color=color)
        set_style_paragraph(st, before=before, after=after, line_pt=size + 8,
                            align=WD_ALIGN_PARAGRAPH.CENTER if not name.startswith("CoverTable") else WD_ALIGN_PARAGRAPH.LEFT)

    # 11) 修正 theme1.xml 与 stylesWithEffects.xml 中的 Calibri 等主题字体，彻底消除缺失字体提示
    patch_theme_fonts(doc)


def patch_theme_fonts(doc: Document):
    """把 theme / styles / stylesWithEffects 中的默认与回退字体统一为 Times New Roman / 宋体 / 黑体。"""
    ns_a = "http://schemas.openxmlformats.org/drawingml/2006/main"
    ns_w = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    fallback_cn = {"微软雅黑", "等线", "等线 Light", "微软雅黑 Light"}
    fallback_en = {"Calibri", "Calibri Light", "Cambria", "Courier", "Courier New"}
    for part in doc.part.package.parts:
        name = str(part.partname)
        if name == "/word/theme/theme1.xml":
            root = etree.fromstring(part.blob)
            for tag, ea_font in (("majorFont", FONT_CN_HEAD), ("minorFont", FONT_CN_BODY)):
                group = root.find(f".//{{{ns_a}}}{tag}")
                if group is None:
                    continue
                for sub, face in (("latin", FONT_EN), ("ea", ea_font), ("cs", FONT_EN)):
                    el = group.find(f"{{{ns_a}}}{sub}")
                    if el is not None:
                        el.set("typeface", face)
                for font in group.findall(f"{{{ns_a}}}font"):
                    if font.get("script") in ("Hans", "Hant"):
                        font.set("typeface", ea_font)
            for el in root.findall(f".//{{{ns_a}}}latin") + root.findall(f".//{{{ns_a}}}cs"):
                if el.get("typeface") in fallback_en:
                    el.set("typeface", FONT_EN)
            part._blob = etree.tostring(root, xml_declaration=True, encoding="UTF-8", standalone=True)
        elif name in ("/word/styles.xml", "/word/stylesWithEffects.xml"):
            # styles.xml 是 XmlPart，必须改其 _element；否则 blob 会在保存时由 element 重新序列化
            is_xml_part = hasattr(part, "_element")
            root = part._element if is_xml_part else etree.fromstring(part.blob)
            for rfonts in root.findall(f".//{{{ns_w}}}rFonts"):
                _clear_theme_font_attrs(rfonts)
                for attr in ("ascii", "hAnsi", "cs"):
                    key = qn(f"w:{attr}")
                    if rfonts.get(key) in fallback_en or rfonts.get(key) == "":
                        rfonts.set(key, FONT_EN)
                ea_key = qn("w:eastAsia")
                if rfonts.get(ea_key) in fallback_cn or rfonts.get(ea_key) == "":
                    rfonts.set(ea_key, FONT_CN_BODY)
            if not is_xml_part:
                part._blob = etree.tostring(root, xml_declaration=True, encoding="UTF-8", standalone=True)


def setup_page(doc: Document):
    sec = doc.sections[0]
    sec.page_width = Cm(PAGE_WIDTH_CM)
    sec.page_height = Cm(PAGE_HEIGHT_CM)
    sec.top_margin = Cm(MARGIN_TOP_BOTTOM_CM)
    sec.bottom_margin = Cm(MARGIN_TOP_BOTTOM_CM)
    sec.left_margin = Cm(MARGIN_LEFT_RIGHT_CM)
    sec.right_margin = Cm(MARGIN_LEFT_RIGHT_CM)
    sec.header_distance = Cm(1.2)
    sec.footer_distance = Cm(1.2)

    # 页脚：小五 9pt 居中，仅“第 X 页”，无中间点/乱码，页码域连续
    footer_p = sec.footer.paragraphs[0]
    footer_p.clear()
    footer_p.style = doc.styles["Footer"]
    footer_p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r0 = footer_p.add_run("第 ")
    set_run_font(r0, FONT_CN_BODY)
    fld_begin = OxmlElement("w:fldChar")
    fld_begin.set(qn("w:fldCharType"), "begin")
    instr = OxmlElement("w:instrText")
    instr.set(qn("xml:space"), "preserve")
    instr.text = "PAGE"
    fld_end = OxmlElement("w:fldChar")
    fld_end.set(qn("w:fldCharType"), "end")
    r2 = footer_p.add_run()
    set_run_font(r2, FONT_CN_BODY)
    r2._r.append(fld_begin)
    r2._r.append(instr)
    r2._r.append(fld_end)
    r3 = footer_p.add_run(" 页")
    set_run_font(r3, FONT_CN_BODY)


def shade_cell(cell, fill: str):
    tcPr = cell._tc.get_or_add_tcPr()
    shd = tcPr.find(qn("w:shd"))
    if shd is None:
        shd = OxmlElement("w:shd")
        tcPr.append(shd)
    shd.set(qn("w:val"), "clear")
    shd.set(qn("w:color"), "auto")
    shd.set(qn("w:fill"), fill)


def set_cell_borders(cell, color="BFBFBF", sz="4", val="single"):
    tcPr = cell._tc.get_or_add_tcPr()
    borders = tcPr.find(qn("w:tcBorders"))
    if borders is None:
        borders = OxmlElement("w:tcBorders")
        tcPr.append(borders)
    for edge in ("top", "left", "bottom", "right"):
        el = borders.find(qn(f"w:{edge}"))
        if el is None:
            el = OxmlElement(f"w:{edge}")
            borders.append(el)
        el.set(qn("w:val"), val)
        el.set(qn("w:sz"), sz)
        el.set(qn("w:space"), "0")
        el.set(qn("w:color"), color)


def set_row_cant_split(row):
    trPr = row._tr.get_or_add_trPr()
    if trPr.find(qn("w:cantSplit")) is None:
        trPr.append(OxmlElement("w:cantSplit"))


def fit_table_widths(widths: List[float], cols: int) -> List[float]:
    """把表格列宽等比缩放到版心宽度之内，防止表格越界撑出空白。"""
    if not widths or len(widths) != cols:
        return [CONTENT_WIDTH_CM / cols] * cols
    total = sum(widths)
    if total <= 0:
        return [CONTENT_WIDTH_CM / cols] * cols
    scale = min(1.0, CONTENT_WIDTH_CM / total)
    return [round(w * scale, 3) for w in widths]


def add_caption(doc: Document, text: str, before: bool = False):
    """表题：Caption 样式，keep_with_next 保证表题与表格同页。"""
    p = doc.add_paragraph(style="Caption")
    p.add_run(text)
    return p


def add_para(doc: Document, text: str, bold=False, size=None, indent=True, align=None):
    """正文段落：统一 Normal 样式，size 参数保留兼容但被忽略。"""
    p = doc.add_paragraph(style="Normal")
    if not indent:
        p.paragraph_format.first_line_indent = Pt(0)
        ppr = p._p.get_or_add_pPr()
        ind = ppr.find(qn("w:ind"))
        if ind is not None and qn("w:firstLineChars") in ind.attrib:
            del ind.attrib[qn("w:firstLineChars")]
    if align is not None:
        p.alignment = align
    r = p.add_run(text)
    if bold:
        r.bold = True
    return p


def add_bullets(doc: Document, items: List[str]):
    for it in items:
        p = doc.add_paragraph(style="List Bullet")
        p.add_run(it)


def add_table(doc: Document, caption: str, headers: List[str], rows: List[List[str]],
              widths: List[float] = None, font_size=None):
    """真 Word 表格：表题在上方，表头加粗，TableText/TableHeader 五号 10.5pt 宋体，居中，不留空段。"""
    add_caption(doc, caption)
    table = doc.add_table(rows=1, cols=len(headers))
    table.style = "Table Grid"
    table.alignment = WD_TABLE_ALIGNMENT.CENTER
    table.autofit = False
    hdr = table.rows[0].cells
    for i, h in enumerate(headers):
        hdr[i].text = ""
        p = hdr[i].paragraphs[0]
        p.style = doc.styles["TableHeader"]
        p.add_run(str(h))
        shade_cell(hdr[i], "F2F2F2")
        hdr[i].vertical_alignment = WD_ALIGN_VERTICAL.CENTER
    trPr = table.rows[0]._tr.get_or_add_trPr()
    tbl_header = OxmlElement("w:tblHeader")
    tbl_header.set(qn("w:val"), "true")
    trPr.append(tbl_header)
    set_row_cant_split(table.rows[0])

    for row in rows:
        cells = table.add_row().cells
        set_row_cant_split(table.rows[-1])
        for i, val in enumerate(row):
            cells[i].text = ""
            p = cells[i].paragraphs[0]
            p.style = doc.styles["TableText"]
            p.add_run(str(val))
            cells[i].vertical_alignment = WD_ALIGN_VERTICAL.CENTER

    col_widths = fit_table_widths(widths, len(headers))
    for i, w in enumerate(col_widths):
        table.columns[i].width = Cm(w)
    for row in table.rows:
        for i, w in enumerate(col_widths):
            row.cells[i].width = Cm(w)
    return table


def add_code_lines(doc: Document, lines: List[str]):
    """统一代码块：单一 CodeBlock 段落 + 软换行，不插入空段，保留原始缩进空格。"""
    clean = [line.expandtabs(4) for line in lines if line.strip()]
    p = doc.add_paragraph(style="CodeBlock")
    for idx, line in enumerate(clean):
        if idx:
            p.add_run().add_break(WD_BREAK.LINE)
        p.add_run(line)
    return p, len(clean)


def add_code_block(doc: Document, spec: Dict):
    """标题由调用方统一生成（5.x），此处只输出 文件/类/方法标签 + 代码 + 说明。"""
    label = doc.add_paragraph(style="CodeLabel")
    set_run_font(label.add_run(
        f"文件：app/src/main/java/com/example/lostfound/{spec['rel']}  "
        f"类：{spec['cls']}  方法：{spec['method']}"), FONT_CN_BODY)
    _, count = add_code_lines(doc, extract_code(spec))
    note = doc.add_paragraph(style="CodeNote")
    set_run_font(note.add_run(
        f"说明：{spec['desc']}  对应截图/表：{spec['shots']}。代码共 {count} 行（≤30 行）。"), FONT_CN_BODY)


def add_picture_fit(run, path):
    """图片按宽高双上限等比缩放：居中、不撑满页、不制造前后空白页。"""
    from docx.image.image import Image as DocxImage
    im = DocxImage.from_file(str(path))
    max_w = Cm(MAX_IMAGE_WIDTH_CM)
    max_h = Cm(MAX_IMAGE_HEIGHT_CM)
    scale = min(max_w / im.px_width, max_h / im.px_height)
    return run.add_picture(str(path), width=int(im.px_width * scale), height=int(im.px_height * scale))


def find_screenshot(spec: Dict):
    if not spec.get("applicable", True):
        return None
    default_name = f"{FILE_STUDENT_ID}_{FILE_STUDENT_NAME}_截图{spec['num']:02d}_{spec['short']}.png"
    exts = (".png", ".jpg", ".jpeg", ".PNG", ".JPG", ".JPEG")
    candidates = [SCREENSHOT_DIR / default_name]
    for ext in exts:
        candidates.append(SCREENSHOT_DIR / (Path(default_name).stem + ext))
    if SCREENSHOT_DIR.exists():
        for ext in ("*.png", "*.jpg", "*.jpeg", "*.PNG", "*.JPG"):
            candidates.extend(sorted(SCREENSHOT_DIR.glob(f"*截图{spec['num']:02d}_*{ext[1:]}")))
    seen = set()
    for c in candidates:
        if c in seen:
            continue
        seen.add(c)
        if c.exists() and c.is_file():
            return c
    return None


def add_compact_box(doc: Document, lines: List[Tuple[str, str]], fill="F5F5F5", border="C8C8C8"):
    """紧凑占位/不适用框：随内容高度，浅灰底细边框，不占整页、不留额外空段。"""
    table = doc.add_table(rows=1, cols=1)
    table.style = "Table Grid"
    table.alignment = WD_TABLE_ALIGNMENT.CENTER
    table.autofit = False
    table.columns[0].width = Cm(MAX_IMAGE_WIDTH_CM)
    cell = table.rows[0].cells[0]
    cell.width = Cm(MAX_IMAGE_WIDTH_CM)
    shade_cell(cell, fill)
    set_cell_borders(cell, color=border, sz="4")
    set_row_cant_split(table.rows[0])
    cell.text = ""
    for idx, (text, style_name) in enumerate(lines):
        p = cell.paragraphs[0] if idx == 0 else cell.add_paragraph()
        p.style = doc.styles[style_name]
        p.add_run(text)
    return table


def add_placeholder(doc: Document, spec: Dict):
    default_name = f"{FILE_STUDENT_ID}_{FILE_STUDENT_NAME}_截图{spec['num']:02d}_{spec['short']}.png"
    return add_compact_box(doc, [
        (f"【待补截图 {spec['num']:02d}：{default_name}】", "PlaceholderTitle"),
        (f"本图证明：{spec['proof']}", "PlaceholderText"),
        (f"拍摄操作提示：{spec['page']}；{spec['steps']}", "PlaceholderText"),
        ("长边要求：≥1280 像素；将图片放入 screenshots 目录后重跑 generate_report.py 自动替换本占位。", "PlaceholderText"),
    ], fill="F7F7F7", border="C8C8C8")


def add_screenshot_entry(doc: Document, spec: Dict, actual_file=None):
    doc.add_heading(f"截图 {spec['num']:02d}：{spec['title']}", level=3)
    if not spec.get("applicable", True):
        add_compact_box(doc, [
            (f"【不适用】截图 {spec['num']:02d}：{spec['title']}（当前工程未实现 Service，无需拍摄）", "PlaceholderTitle"),
            (f"说明：{spec['proof']}", "PlaceholderText"),
        ], fill="F2F2F2", border="C8C8C8")
        return

    page = doc.add_paragraph(style="FigureInfo")
    set_run_font(page.add_run(f"页面/入口：{spec['page']}。拍摄操作：{spec['steps']}"), FONT_CN_BODY)

    if actual_file is None:
        add_placeholder(doc, spec)
    else:
        p_img = doc.add_paragraph(style="FigureImage")  # keep_with_next → 图注与图片同页
        add_picture_fit(p_img.add_run(), actual_file)
        cap = doc.add_paragraph(style="FigureCaption")
        set_run_font(cap.add_run(
            f"图 7-{spec['num']} 截图{spec['num']:02d}：{spec['title']}。"
            f"本图证明：{spec['proof']}（文件：{actual_file.name}）"), FONT_CN_BODY)


# ==================== 生成后自检与修复 ====================
def self_check_and_fix(doc: Document):
    """自检并修复：空段落、多余分页符、重复标题、代码块空行/超行、图片尺寸、图表编号与字体。"""
    fixes = []

    # 1) 删除所有空段落（保留含图片/分页符的段落）
    removed = 0
    for p in list(doc.paragraphs):
        if p.text.strip():
            continue
        xml = p._p
        has_content = any(xml.findall(f".//{qn(tag)}") for tag in
                          ("w:drawing", "w:pict", "w:object", "w:fldChar", "w:instrText"))
        has_page_break = any(b.get(qn("w:type")) == "page" for b in xml.findall(f".//{qn('w:br')}"))
        if not has_content and not has_page_break:
            xml.getparent().remove(xml)
            removed += 1
    if removed:
        fixes.append(f"删除空段落 {removed} 个")

    # 2) 删除除封面后唯一分页符以外的多余分页符 / pageBreakBefore
    breaks = [p for p in doc.paragraphs
              if any(b.get(qn("w:type")) == "page" for b in p._p.findall(f".//{qn('w:br')}"))]
    for p in breaks[1:]:
        for br in list(p._p.findall(f".//{qn('w:br')}")):
            if br.get(qn("w:type")) == "page":
                br.getparent().remove(br)
        if not p.text.strip() and not p._p.findall(f".//{qn('w:drawing')}"):
            p._p.getparent().remove(p._p)
    for p in doc.paragraphs:
        ppr = p._p.find(qn("w:pPr"))
        if ppr is not None and ppr.find(qn("w:pageBreakBefore")) is not None:
            ppr.remove(ppr.find(qn("w:pageBreakBefore")))
    if len(breaks) > 1:
        fixes.append(f"删除多余分页符 {len(breaks) - 1} 处")

    # 3) 标题去重（同名 Heading 只保留第一次出现）
    seen_headings = set()
    dup_removed = 0
    for p in list(doc.paragraphs):
        if not p.style.name.startswith("Heading"):
            continue
        key = re.sub(r"\s+", "", p.text.strip())
        if not key:
            continue
        if key in seen_headings:
            p._p.getparent().remove(p._p)
            dup_removed += 1
        else:
            seen_headings.add(key)
    if dup_removed:
        fixes.append(f"删除重复标题 {dup_removed} 处")

    # 4) 代码块自检：无空行、无制表符、≤30 行、使用 CodeBlock 样式
    code_paras = [p for p in doc.paragraphs if p.style.name == "CodeBlock"]
    for p in code_paras:
        if "\t" in p.text:
            raise RuntimeError("代码块仍含制表符")
        line_count = len(p.text.split("\n"))
        if line_count > 30:
            raise RuntimeError(f"代码块超过 30 行：{line_count}")
        if any(not ln.strip() for ln in p.text.split("\n")):
            raise RuntimeError("代码块含空行")

    # 5) 图片自检：宽高双上限等比缩放、keep_with_next 绑定图注、整块高度不超过版心
    img_style = doc.styles["FigureImage"].element.find(qn("w:pPr"))
    spacing = img_style.find(qn("w:spacing")) if img_style is not None else None
    if spacing is not None and spacing.get(qn("w:lineRule")) == "exact":
        raise RuntimeError("FigureImage 使用了固定行距，会导致图片被裁成细线")
    max_w = Cm(MAX_IMAGE_WIDTH_CM)
    max_h = Cm(MAX_IMAGE_HEIGHT_CM)
    for shape in doc.inline_shapes:
        if shape.width > max_w + 1000 or shape.height > max_h + 1000:
            scale = min(max_w / shape.width, max_h / shape.height)
            shape.width = int(shape.width * scale)
            shape.height = int(shape.height * scale)
            fixes.append("按宽高上限重新缩放越界图片")
    content_height_pt = (PAGE_HEIGHT_CM - 2 * MARGIN_TOP_BOTTOM_CM) * 28.3465
    for idx, p in enumerate(doc.paragraphs):
        if not p._p.findall(f".//{qn('w:drawing')}"):
            continue
        p.paragraph_format.keep_with_next = True
        if idx + 1 >= len(doc.paragraphs) or doc.paragraphs[idx + 1].style.name != "FigureCaption":
            raise RuntimeError(f"图片后未紧跟 FigureCaption 图注：段落 {idx}")
        # 估算「标题 + 页面说明 + 图片 + 图注」整块高度，确保不会拆页或撑出空白页
        ns_wp = "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
        extents = p._p.findall(f".//{{{ns_wp}}}extent")
        img_h_pt = (int(extents[0].get("cy")) / 12700.0) if extents else 0.0
        block_h_pt = img_h_pt + 30 + 20 + 58  # Heading3≈30pt, FigureInfo≈20pt, 多行图注≈58pt
        if block_h_pt > content_height_pt:
            raise RuntimeError(f"图文块高度 {block_h_pt:.1f}pt 超过版心 {content_height_pt:.1f}pt，可能产生空白页")

    # 6) 图表编号连续性与正文引用一致性
    fig_nums = []
    tbl_keys = []
    for p in doc.paragraphs:
        if p.style.name in ("Caption", "FigureCaption"):
            m = re.search(r"图\s*7-(\d+)", p.text)
            if m:
                fig_nums.append(int(m.group(1)))
            m = re.search(r"表\s*(\d+)-(\d+)", p.text)
            if m:
                tbl_keys.append((int(m.group(1)), int(m.group(2))))
    expected_figs = sorted(s["num"] for s in SCREENSHOTS if s.get("applicable", True))
    all_shot_nums = sorted(s["num"] for s in SCREENSHOTS)
    if fig_nums != expected_figs:
        raise RuntimeError(f"图编号不连续或与截图清单不一致：{fig_nums} != {expected_figs}")
    by_chapter = {}
    for ch, num in tbl_keys:
        by_chapter.setdefault(ch, []).append(num)
    for ch, nums in by_chapter.items():
        if nums != list(range(1, len(nums) + 1)):
            raise RuntimeError(f"表 {ch}-x 编号不连续：{nums}")
    body_text = "\n".join(p.text for p in doc.paragraphs)
    for num in set(int(x) for x in re.findall(r"截图\s*(\d{2})", body_text)):
        if num not in all_shot_nums:
            raise RuntimeError(f"正文引用了不存在的截图编号：截图 {num:02d}")

    # 7) 字体自检：所用样式与 docDefaults / theme 均需显式字体，且不含易回退字体
    bad_fonts = {"Calibri", "Calibri Light", "微软雅黑", "等线", "Courier", "Courier New"}
    doc_defaults = doc.styles.element.find(qn("w:docDefaults"))
    if doc_defaults is not None:
        drf = doc_defaults.find(f".//{qn('w:rFonts')}")
        if drf is None or any(not drf.get(qn(f"w:{a}")) for a in ("ascii", "hAnsi", "eastAsia", "cs")):
            raise RuntimeError("docDefaults 未显式设置中英文字体")
    used_styles = {p.style.name for p in doc.paragraphs}
    for tbl in doc.tables:
        for row in tbl.rows:
            for cell in row.cells:
                used_styles.update(p.style.name for p in cell.paragraphs)
    used_styles.update(("Normal", "Heading 1", "Heading 2", "Heading 3", "Footer", "Header",
                        "Caption", "FigureCaption", "CodeLabel", "CodeBlock", "CodeNote",
                        "TableText", "TableHeader", "List Bullet"))
    for style_name in ("Caption", "FigureCaption", "Heading 1", "Heading 2", "Heading 3"):
        rpr = doc.styles[style_name].element.find(qn("w:rPr"))
        color = rpr.find(qn("w:color")) if rpr is not None else None
        if color is not None and color.get(qn("w:themeColor")):
            raise RuntimeError(f"样式 {style_name} 仍带主题色，可能出现蓝色标题/图注")
    for style_name in used_styles:
        if style_name not in doc.styles:
            continue
        st = doc.styles[style_name]
        rpr = st.element.find(qn("w:rPr"))
        rfonts = rpr.find(qn("w:rFonts")) if rpr is not None else None
        if rfonts is None or not rfonts.get(qn("w:eastAsia")) or not rfonts.get(qn("w:ascii")):
            raise RuntimeError(f"样式 {style_name} 未显式设置中英文字体")
        for attr in ("ascii", "hAnsi", "eastAsia", "cs"):
            face = rfonts.get(qn(f"w:{attr}"))
            if face and face in bad_fonts:
                raise RuntimeError(f"样式 {style_name} 含易回退字体 {face}")
    for part in doc.part.package.parts:
        if str(part.partname) in ("/word/theme/theme1.xml", "/word/styles.xml", "/word/stylesWithEffects.xml",
                                  "/word/document.xml", "/word/footer1.xml"):
            text = part.blob.decode("utf-8", "ignore")
            found = bad_fonts.intersection(set(re.findall(r'typeface="([^"]+)"', text)) |
                                           set(re.findall(r'w:(?:ascii|hAnsi|eastAsia|cs)="([^"]+)"', text)))
            if found:
                raise RuntimeError(f"{part.partname} 仍含缺失/回退字体：{sorted(found)}")

    if not doc.inline_shapes:
        fixes.append("警告：文档中无内嵌图片")
    return fixes


# ==================== 文档内容 ====================
def build_document():
    doc = Document()
    configure_styles(doc)
    setup_page(doc)
    doc.core_properties.title = f"{PROJECT} 期末项目实验报告"
    doc.core_properties.author = DEV_NAME
    doc.core_properties.subject = COURSE

    # ---------- 封面（全部使用 Cover* 样式，无空段落堆叠） ----------
    p = doc.add_paragraph(style="CoverTitle")
    p.add_run(SCHOOL)

    p = doc.add_paragraph(style="CoverSubtitle")
    p.add_run(f"《{COURSE}》期末项目实验报告")

    p = doc.add_paragraph(style="CoverTopic")
    p.add_run(f"{TOPIC} · {PROJECT}")

    p = doc.add_paragraph(style="CoverNote")
    p.add_run("Android（Java）原生应用 · 本地 SQLite + SharedPreferences + 广播")

    cover_rows = [
        ["学    校", SCHOOL],
        ["选题 / 项目", f"{TOPIC} / {PROJECT}"],
        ["工程 / 包名", r"D:\workspace\LostFound / com.example.lostfound"],
        ["开 发 者", f"{DEV_NAME}（请统一替换为真实姓名）"],
        ["学    号", f"{DEV_ID}（请统一替换为真实学号）"],
        ["日    期", "2026 年 12 月"],
    ]
    t = doc.add_table(rows=0, cols=2)
    t.alignment = WD_TABLE_ALIGNMENT.CENTER
    t.autofit = False
    t.columns[0].width = Cm(3.6)
    t.columns[1].width = Cm(11.0)
    for k, v in cover_rows:
        cells = t.add_row().cells
        set_row_cant_split(t.rows[-1])
        cells[0].width = Cm(3.6)
        cells[1].width = Cm(11.0)
        cells[0].text = ""
        cells[1].text = ""
        p0 = cells[0].paragraphs[0]
        p0.style = doc.styles["CoverTableLabel"]
        p0.alignment = WD_ALIGN_PARAGRAPH.RIGHT
        p0.add_run(k + "：")
        p1 = cells[1].paragraphs[0]
        p1.style = doc.styles["CoverTableValue"]
        p1.add_run(v)
    warn = doc.add_paragraph(style="CoverWarning")
    warn.add_run("提交前提醒：请将报告中的“你的姓名 / 你的学号”、文件名前缀“学号_姓名”、"
                 "截图文件名以及设置页 strings.xml 中 settings_about_developer 统一替换为真实姓名与学号。")

    doc.add_page_break()  # 封面与正文之间唯一的分页符

    # ---------- ① 实验名称、环境信息 ----------
    doc.add_heading("① 实验名称、环境信息", level=1)
    add_para(doc, f"实验名称：《{COURSE}》期末项目实战——{TOPIC}「{PROJECT}」。")
    add_para(doc, "本项目是一款面向校园场景的失物招领 Android 原生应用，使用 Java 与 XML 布局开发，"
                  "围绕“寻物/招领发布—浏览搜索—详情联系—标记完成/删除—登录注册与个人资料—备份与本地小助手”"
                  "形成完整业务闭环。所有数据保存在本机 SQLite 与 SharedPreferences 中，不依赖网络与第三方服务。")

    add_table(doc, "表 1-1 开发与运行环境（以真实工程配置为准）",
              ["项目", "真实配置"],
              [
                  ["学校 / 课程", f"{SCHOOL} / 《{COURSE}》"],
                  ["选题 / 项目名", f"{TOPIC} / {PROJECT}"],
                  ["开发环境", "Windows 11 + Android Studio（Gradle 同步构建）；命令行可用 gradlew.bat"],
                  ["JDK", "17.0.16 LTS（Java 编译器源/目标兼容级别为 Java 11）"],
                  ["Gradle / AGP", "Gradle 9.5.0（wrapper）；Android Gradle Plugin 9.3.0"],
                  ["SDK 版本", "compileSdk 37、targetSdk 37、minSdk 24（Android 7.0 及以上）"],
                  ["核心依赖", "AppCompat 1.6.1、Material 1.10.0、RecyclerView 1.3.2、CardView 1.0.0、"
                               "SwipeRefreshLayout 1.1.0、ConstraintLayout 2.1.4、Activity KTX 1.8.0；"
                               "JSON 使用 Android 内置 org.json，不引入 Glide/Gson 等第三方库"],
                  ["测试设备", "Android Studio 模拟器 Medium Phone（API 37，x86_64，sdk_gphone16k_x86_64）"],
                  ["应用包名", "com.example.lostfound，versionName 1.0"],
              ], widths=[3.4, 12.6])

    add_para(doc, "工程采用按职责分层、按功能模块组织的结构：界面层（Activity/Adapter）、数据层（DbHelper/DAO/Model）、"
                  "工具层（Constants/SpUtils/PasswordUtils/ImageUtils/AvatarUtils/BackupManager/ChatRuleEngine）与资源层（layout/drawable/values/values-night/assets）。")
    add_table(doc, "表 1-2 工程结构与主要模块",
              ["路径/模块", "主要内容与职责"],
              [
                  ["app/src/main/java/com/example/lostfound/", "8 个 Activity：LoginActivity、MainActivity、ItemListActivity、"
                                                               "EditItemActivity、ItemDetailActivity、SettingsActivity、ProfileActivity、ChatActivity"],
                  ["LostFoundApp.java", "Application 入口：启动时读取 sp_theme_mode 应用夜间模式，并触发 DbHelper 初始化（onOpen 复制种子照片并回填 photo_path）"],
                  ["db / dao / model", "DbHelper（SQLiteOpenHelper，版本 4）；ItemDao、UserDao；Item、User 实体"],
                  ["adapter", "ItemAdapter（列表卡片与缩略图绑定）、ChatAdapter（用户/机器人两套聊天气泡）"],
                  ["util", "Constants、SpUtils、PasswordUtils（SHA-256）、ImageUtils（物品照片压缩）、AvatarUtils（头像）、BackupManager（JSON 备份）、ChatRuleEngine（本地规则）"],
                  ["res/layout", "13 个布局：登录/首页/列表/详情/编辑/设置/资料/聊天、列表与最新信息卡片、聊天气泡、chip 等"],
                  ["res/values + values-night", "colors.xml、themes.xml、styles.xml、strings.xml 深浅两套黄色主题资源"],
                  ["assets/seed_photos/", "seed_keys.jpg、seed_card.jpg、seed_book.jpg 三张种子物品照片"],
                  ["Service 说明", "当前工程没有 Service 子类，AndroidManifest.xml 中也未注册 ReminderService；提醒 Service 未实现（见 ③/⑨ 说明）"],
              ], widths=[4.2, 11.8])

    add_para(doc, "说明：此前规划中提到的独立类“SeedPhotoHelper”在当前真实工程中并不存在，"
                  "种子照片复制与 photo_path 回填由 DbHelper.ensureSeedPhotos() 在 onOpen() 中完成，本报告按真实代码描述。")

    # ---------- ② 需求分析 ----------
    doc.add_heading("② 需求分析", level=1)
    doc.add_heading("2.1 功能需求列表", level=2)
    add_para(doc, "结合选题4“校园失物/招领助手”的最低要求与后续迭代，真实工程包含以下功能（每条均对应具体页面与代码）：")
    add_table(doc, "表 2-1 功能需求列表（操作—结果—页面）",
              ["编号", "功能", "用户操作", "系统结果", "对应页面"],
              [
                  ["F01", "登录 / 注册与会话持久化", "输入账号密码登录；或切换注册页填写账号、密码、确认密码、昵称、联系方式",
                   "密码以 SHA-256 哈希比对；登录/注册成功写入 SharedPreferences 会话并进入主界面；重启自动跳过登录页",
                   "LoginActivity → MainActivity"],
                  ["F02", "首页统计与信息流", "进入首页查看问候卡、最近浏览、最新信息、寻物/招领入口",
                   "显示登录用户昵称/头像；统计待认领、已找回、我发布的条数；最新 4 条带真实照片或类别占位图",
                   "MainActivity"],
                  ["F03", "列表展示与搜索筛选", "浏览卡片、输入关键词、点击类型/状态/类别 Chip",
                   "标题/描述 LIKE 搜索叠加类型、状态、类别组合筛选；结果为空显示空状态；支持下拉刷新",
                   "ItemListActivity"],
                  ["F04", "发布 / 编辑信息", "点击寻物/招领入口或“发布”进入表单，填写类型、类别、标题、描述、地点、联系方式、状态并可选照片",
                   "必填与长度校验；寻物/招领入口及编辑模式锁定类型；保存后广播并回传 EXTRA_ITEM_ID",
                   "EditItemActivity"],
                  ["F05", "详情展示与联系", "点击卡片进入详情，点击大图预览，点击“联系TA”",
                   "展示大图/类别占位、标题、类型/状态标签、描述、地点、时间、联系方式、发布者；大图全屏预览；弹窗显示联系方式",
                   "ItemDetailActivity"],
                  ["F06", "删除与状态流转", "本人记录右滑/长按/详情删除或“标记已找回/已招领”",
                   "删除前 AlertDialog 二次确认；确认后更新数据库、发送 ACTION_DATA_CHANGED 广播，列表与统计自动刷新",
                   "ItemListActivity / ItemDetailActivity"],
                  ["F07", "发布者权限控制", "用小黄同学登录访问林同学记录，或反之",
                   "仅发布者显示/可执行编辑、删除、状态切换；非本人只读，仅可查看与联系TA，并显示“仅发布者可编辑或删除”",
                   "ItemListActivity / ItemDetailActivity / EditItemActivity"],
                  ["F08", "事件进阶：下拉刷新、左滑删除、长按菜单", "列表顶部下拉；左滑本人卡片；长按卡片",
                   "SwipeRefreshLayout 重新查询并刷新；onChildDraw 自绘珊瑚橙删除背景并弹确认框；长按按身份显示不同菜单",
                   "ItemListActivity"],
                  ["F09", "设置、主题与个人资料", "设置默认发布类型、清空最近浏览、切换主题；进入个人资料修改昵称/联系方式/头像",
                   "写入 SharedPreferences；主题立即生效且重启保持；资料同步 user 表当前用户；最近浏览/首页 onResume 刷新",
                   "SettingsActivity / ProfileActivity"],
                  ["F10", "数据备份导出 / 导入", "设置页点击“导出备份”“导入备份”",
                   "导出 user/item JSON 到应用专属外部 Documents；导入前确认，事务内覆盖并处理外键，成功后广播刷新",
                   "SettingsActivity（BackupManager）"],
                  ["F11", "本地失物招领小助手", "点击快捷问题或手动输入“怎么发布/有没有耳机”等",
                   "本地规则匹配回复；搜索类联动 ItemDao 返回前 3 条；聊天记录持久化最近 20 条；支持清空历史",
                   "ChatActivity（ChatRuleEngine）"],
                  ["F12", "种子照片接入与回退占位", "首次/旧库启动应用并浏览首页、列表、详情、编辑页",
                   "assets/seed_photos 复制到内部目录并回填三条种子记录 photo_path；无图/文件丢失时回退类别彩色占位图",
                   "DbHelper / ImageUtils 及各展示页"],
                  ["N01", "待认领提醒 Service（未实现）", "—",
                   "当前代码无 Service 类与 Manifest 注册，不提供后台定时提醒；综合机制使用广播实现（不虚报）",
                   "不适用"],
              ], widths=[1.1, 2.7, 4.0, 6.0, 2.2], font_size=8.5)

    doc.add_heading("2.2 用户角色、登录会话与权限模型", level=2)
    add_para(doc, "系统不连接服务器，采用“本地账号 + 本地会话”的轻量模型。未登录时只能停留在 LoginActivity；"
                  "登录成功后 SharedPreferences 保存当前用户 id/账号，SpUtils.getCurrentUserId() 返回登录用户 id（未登录回退默认 1），"
                  "所有“我发布的”统计、发布归属、编辑/删除/状态按钮权限、设置页资料更新均以该 id 为准。")
    add_table(doc, "表 2-2 用户角色与操作权限",
              ["角色", "进入条件", "可执行操作", "受限说明"],
              [
                  ["未登录访客", "无会话或已退出登录", "登录、注册", "Manifest 中业务 Activity 均 exported=false；退出登录用 CLEAR_TASK 清栈，返回键无法回到业务页"],
                  ["登录用户（发布者本人）", "SpUtils.isLoggedIn() 为真，且 item.userId == getCurrentUserId()",
                   "查看详情、联系TA、编辑、删除、标记已找回/已招领、左滑删除、上传照片",
                   "编辑模式不能把寻物改成招领或反之；删除必须二次确认"],
                  ["登录用户（非发布者）", "已登录但 item.userId != 当前登录用户 id",
                   "查看详情、联系TA；长按/更多仅“查看详情/联系TA”",
                   "隐藏编辑/删除/状态切换按钮；左滑提示“仅发布者可删除”；直接带 EXTRA_ITEM_ID 进编辑页会被拒绝并关闭"],
              ], widths=[3.0, 3.6, 5.2, 4.2], font_size=8.8)

    doc.add_heading("2.3 选做加分项实现情况（如实列出）", level=2)
    add_table(doc, "表 2-3 选做加分项对照（累计最高 8 分以教师验收为准）",
              ["指导书选做项", "实现情况", "证据/说明"],
              [
                  ["① 用户登录注册体系完整并持久化会话", "已实现",
                   "LoginActivity 单页切换登录/注册；UserDao login/registerUser；PasswordUtils SHA-256；SpUtils 会话持久化；退出登录清栈（截图 01~03、21）"],
                  ["② 通过网络获取 JSON 数据并展示", "未实现", "项目定位纯本地离线应用，无网络权限与 HTTP 代码"],
                  ["③ 自定义 Content Provider 跨应用共享", "未实现", "选题4 非必做，未实现 Provider"],
                  ["④ 数据导出/导入或本地备份", "已实现", "BackupManager 导出/导入 JSON；专属外部 Documents 目录，无需危险权限（截图 25、26）"],
                  ["⑤ 界面主题美化、深色模式适配", "已实现", "values/values-night 黄色主题、4 处自定义主题切换、LostFoundApp 启动应用、EdgeToEdge Insets（截图 04、23、24）"],
                  ["⑥ 事件处理进阶（下拉刷新、滑动删除、手势）", "已实现", "SwipeRefreshLayout 下拉刷新、ItemTouchHelper 左滑自绘删除、长按快捷菜单（截图 18~20）"],
                  ["⑦ 多媒体功能（录音描述、拍照上传）", "部分实现（不计满分）",
                   "已实现系统图片选择器选图 + 采样压缩 + 本地保存 + 相册回显；未实现相机拍照与录音，不按选做⑦申报"],
                  ["⑧ 简易问答机器人或聊天窗口", "已实现", "ChatActivity + ChatRuleEngine 本地规则问答，搜索联动 ItemDao，记录持久化 20 条（截图 28）"],
              ], widths=[4.8, 2.4, 8.8], font_size=8.8)
    add_para(doc, "以上仅如实列出工程已实现能力：对应选做①④⑤⑥⑧（其中⑦仅部分实现不申报），不虚报②③与 Service 定时提醒；最终加分以教师验收演示为准。")

    # ---------- ③ 总体设计 ----------
    doc.add_heading("③ 总体设计", level=1)
    doc.add_heading("3.1 功能模块划分", level=2)
    add_table(doc, "表 3-1 功能模块与代码落点",
              ["模块", "核心类/文件", "主要职责"],
              [
                  ["应用与主题模块", "LostFoundApp、Constants、SpUtils、res/values(+night)/themes.xml",
                   "启动读取 sp_theme_mode 应用夜间模式；触发数据库初始化；集中管理常量与 SP key"],
                  ["认证与会话模块", "LoginActivity、UserDao、PasswordUtils、SpUtils",
                   "登录/注册表单校验、SHA-256 密码哈希、账号唯一性检查、会话写入/清除"],
                  ["首页模块", "MainActivity、activity_main.xml、item_latest_row.xml、item_chip.xml",
                   "问候与统计、搜索快捷入口、寻物/招领入口（类型锁定）、最近浏览、最新 4 条、小助手横幅、底部导航"],
                  ["列表与事件模块", "ItemListActivity、ItemAdapter、item_list_card.xml",
                   "RecyclerView 列表、LIKE 搜索 + 组合筛选、下拉刷新、左滑删除自绘、长按菜单、广播动态注册"],
                  ["发布/编辑模块", "EditItemActivity、activity_edit_item.xml、ImageUtils",
                   "新增/编辑表单、类型锁定、状态文案、必填校验、照片选择/压缩/移除、保存回传与广播"],
                  ["详情模块", "ItemDetailActivity、activity_item_detail.xml",
                   "按 id 查询、记录最近浏览、大图与预览、联系TA、标记状态、编辑/删除与发布者权限"],
                  ["设置与资料模块", "SettingsActivity、ProfileActivity、AvatarUtils、BackupManager",
                   "主题模式、默认类型、最近浏览清空、个人资料/本地头像、备份导出导入、退出登录、关于版权"],
                  ["聊天模块", "ChatActivity、ChatAdapter、ChatRuleEngine、SpUtils",
                   "快捷问题、聊天气泡、本地规则、搜索联动、最近 20 条持久化与清空"],
                  ["数据层", "DbHelper、ItemDao、UserDao、Item、User",
                   "SQLite 建库/升级/种子/种子照片回填；CRUD、搜索筛选、聚合统计、账号查询"],
                  ["公共工具层", "Constants、SpUtils、PasswordUtils、ImageUtils、AvatarUtils",
                   "常量、SP、SHA-256、图片采样压缩与占位、头像保存与加载"],
              ], widths=[2.8, 5.4, 7.8], font_size=8.8)

    doc.add_heading("3.2 页面跳转、Intent 传参与回传", level=2)
    add_para(doc, "Manifest 中 LoginActivity 为唯一 LAUNCHER 入口（exported=true），其余 7 个 Activity 均 exported=false；"
                  "所有页面使用 EdgeToEdge 并通过 WindowInsets 处理状态栏/导航栏，顶部统一显式返回按钮。")
    add_table(doc, "表 3-2 页面跳转、extra 参数与结果回传",
              ["起点 → 终点", "触发操作", "Intent extra / Flags", "返回与刷新"],
              [
                  ["LoginActivity → MainActivity", "登录/注册成功；或启动时检测已登录", "无；startActivity 后 finish()", "登录页不保留在返回栈"],
                  ["MainActivity → EditItemActivity", "首页寻物/招领入口卡片", "extra_preset_type = lost/found；extra_type_locked = true", "保存后发 ACTION_DATA_CHANGED 并 finish，首页 onResume 刷新"],
                  ["MainActivity → EditItemActivity", "首页右下角“+ 发布”", "无（新增模式，读取默认发布类型，可切换）", "同上"],
                  ["MainActivity → ItemDetailActivity", "点击最新信息卡片", "extra_item_id（long）", "详情页记录最近浏览；返回后首页 onResume 刷新最近浏览"],
                  ["MainActivity → ItemListActivity", "搜索快捷入口、最近/最新“查看全部”、“我的发布”、底部导航“列表”", "无（默认全部）；ItemListActivity 支持读取 extra_filter_type 自动选中类型", "返回首页 onResume 刷新"],
                  ["MainActivity → ChatActivity", "小助手横幅或快捷入口“小助手”", "无", "聊天记录由 SpUtils 持久化"],
                  ["MainActivity → SettingsActivity", "底部导航“设置”或顶部/问候卡头像", "无", "设置页 onResume 刷新个人资料卡与最近浏览条数"],
                  ["ItemListActivity → ItemDetailActivity", "点击卡片（本人/非本人均可）", "extra_item_id", "详情页可编辑/标记/删除"],
                  ["ItemListActivity → EditItemActivity", "长按/更多菜单“编辑”（仅本人）", "extra_item_id", "保存广播刷新列表"],
                  ["ItemDetailActivity → EditItemActivity", "详情“编辑”（仅本人）", "extra_item_id；使用 ActivityResultLauncher 启动", "EditItem 保存后 setResult(RESULT_OK, intent) 回传 extra_item_id；详情收到 RESULT_OK 调 reloadItem()"],
                  ["SettingsActivity → ProfileActivity", "点击个人资料卡", "无", "资料保存后广播并 finish，设置页/首页 onResume 刷新"],
                  ["SettingsActivity → LoginActivity", "退出登录确认", "FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK", "清空返回栈，返回键无法回到已登录业务页"],
                  ["ItemListActivity / ItemDetailActivity 自身", "编辑页/删除/标记等返回", "—", "监听 ACTION_DATA_CHANGED 或 onStart/onResume 重新查询"],
              ], widths=[4.0, 4.3, 4.4, 3.3], font_size=8.5)

    add_para(doc, "结构化页面跳转示意（可后续替换为流程图）：")
    flow_lines = [
        "LoginActivity（LAUNCHER，未登录）──登录/注册成功──▶ MainActivity",
        "MainActivity ──寻物/招领入口(EXTRA_PRESET_TYPE + EXTRA_TYPE_LOCKED)──▶ EditItemActivity",
        "MainActivity ──+发布(无 extra)──▶ EditItemActivity",
        "MainActivity ──查看全部/列表导航──▶ ItemListActivity ──卡片(EXTRA_ITEM_ID)──▶ ItemDetailActivity",
        "ItemListActivity ──长按/更多-编辑(EXTRA_ITEM_ID)──▶ EditItemActivity",
        "ItemDetailActivity ──编辑(EXTRA_ITEM_ID, ActivityResultLauncher)──▶ EditItemActivity ──RESULT_OK(EXTRA_ITEM_ID)──▶ 详情刷新",
        "MainActivity ──设置/头像──▶ SettingsActivity ──个人资料卡──▶ ProfileActivity",
        "MainActivity / MainActivity快捷入口 ──小助手──▶ ChatActivity",
        "SettingsActivity ──退出登录(CLEAR_TASK)──▶ LoginActivity",
    ]
    add_code_lines(doc, flow_lines)

    doc.add_heading("3.3 权限清单与安全说明", level=2)
    add_table(doc, "表 3-3 权限、存储与安全设计清单",
              ["项目", "实现方式", "说明"],
              [
                  ["Manifest 权限", "未声明任何 <uses-permission>（无存储/相机/网络危险权限）",
                   "图片选择使用 ActivityResultContracts.GetContent()（image/*），由系统选择器授权单次读取"],
                  ["登录 Activity", "LoginActivity exported=true 且为唯一 LAUNCHER；Main 等 exported=false",
                   "从 Manifest 入口层面阻止外部直接拉起业务页面"],
                  ["密码存储", "PasswordUtils.hashPassword() 使用 SHA-256 返回十六进制字符串",
                   "数据库 password_hash 不存明文；内置账号默认密码 123456 仅用于演示，哈希后入库"],
                  ["会话存储", "SharedPreferences 文件 lostfound_sp，全部 key 以 sp_ 前缀统一在 Constants 定义",
                   "登录态、用户 id、账号、主题、最近浏览、聊天记录、头像路径；按用户隔离昵称/联系方式/默认类型"],
                  ["物品照片存储", "filesDir/item_photos/item_<timestamp>.jpg，数据库 photo_path 保存绝对路径",
                   "不保存临时 Uri；相册选图压缩至最长边 1080px、JPEG 85；删除记录时清理本地照片（仅应用目录内）"],
                  ["头像存储", "filesDir/avatar/avatar.jpg（临时 avatar_pending.jpg，保存时提交）",
                   "BitmapFactory inSampleSize 压缩至长边约 512px，圆形显示；取消不污染原头像"],
                  ["备份存储", "getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)/lostfound_backup_yyyyMMdd_HHmmss.json",
                   "应用专属外部目录，不需要存储权限；导入在事务中执行，异常回滚"],
                  ["数据权限", "SpUtils.isCurrentUserItem(item) 以当前登录 userId 判断发布者",
                   "列表/详情/编辑入口/状态更新/删除均有发布者守卫，非本人只读"],
              ], widths=[3.2, 6.4, 6.4], font_size=8.6)

    doc.add_heading("3.4 广播、Service 与生命周期", level=2)
    add_para(doc, "数据变更广播 action 为 com.example.lostfound.DATA_CHANGED（Constants.ACTION_DATA_CHANGED）。"
                  "发送方均设置 setPackage(getPackageName())，仅本应用接收；ItemListActivity 在 onStart() 使用 "
                  "ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED) 动态注册，在 onStop() 注销；"
                  "MainActivity 在 onResume()、SettingsActivity 在 onResume() 重新读取数据库/SP，形成双层刷新保障。")
    add_table(doc, "表 3-4 数据变更广播发送与接收位置",
              ["位置", "触发时机", "动作"],
              [
                  ["EditItemActivity.save()/sendDataChanged()", "新增或编辑保存成功", "更新数据库后发送 ACTION_DATA_CHANGED"],
                  ["ItemListActivity.confirmDelete()/markResolved()", "删除确认、标记已找回/已招领", "更新数据库后发送 ACTION_DATA_CHANGED"],
                  ["ItemDetailActivity.confirmDelete()/markResolved()", "详情删除或标记完成", "更新数据库后发送 ACTION_DATA_CHANGED"],
                  ["SettingsActivity.clearRecentViewed()/doImportBackup()", "清空最近浏览、导入备份成功", "发送 ACTION_DATA_CHANGED"],
                  ["ProfileActivity.saveProfile()", "保存个人资料/头像", "更新 user 表当前用户后发送 ACTION_DATA_CHANGED"],
                  ["ItemListActivity.onStart()/onStop()", "列表可见/不可见", "动态注册/注销 BroadcastReceiver，onReceive 调 loadItems()"],
                  ["MainActivity.onResume()/SettingsActivity.onResume()", "返回页面", "重新加载统计/最近浏览/最新信息/个人资料卡"],
              ], widths=[5.6, 4.4, 6.0], font_size=8.8)

    add_para(doc, "Service 说明（如实）：当前工程没有继承 android.app.Service 的类，AndroidManifest.xml 中也没有 <service> 声明，"
                  "规划中的 ReminderService（待认领提醒）未实现。因此指导书综合机制按“广播机制正常”满足，不主张“Service + 广播”双项；"
                  "第⑦章截图 27 标注为不适用，第⑨章自检表对应项写“待确认/不适用”。")
    add_para(doc, "主题与 View 生命周期：LostFoundApp.onCreate() 在进程启动最早阶段读取 SpUtils.getThemeMode() 并调用 "
                  "AppCompatDelegate.setDefaultNightMode()，早于任意 Activity 的 setContentView；SettingsActivity 切换主题时写 sp_theme_mode "
                  "并立即调用 setDefaultNightMode，Activity 自动重建，重启后仍保持。所有页面使用 EdgeToEdge.enable(this) 并通过 "
                  "WindowInsetsCompat.Type.systemBars() 为顶部标题栏/底部导航/列表底部 padding 留出安全区。")

    doc.add_heading("3.5 SharedPreferences key 约定", level=2)
    add_table(doc, "表 3-5 SharedPreferences key（Constants 统一定义，sp_ 前缀）",
              ["常量", "实际 key", "用途"],
              [
                  ["SP_NAME", "lostfound_sp", "SharedPreferences 文件名"],
                  ["SP_LOGGED_IN / SP_LOGGED_IN_USER_ID / SP_LOGGED_IN_ACCOUNT", "sp_logged_in / sp_logged_in_user_id / sp_logged_in_account",
                   "登录会话：是否登录、登录用户 id、账号"],
                  ["SP_CURRENT_USER_ID", "sp_current_user_id", "当前用户 id（登录时同步；未登录回退默认 1）"],
                  ["SP_NICKNAME / SP_CONTACT / SP_DEFAULT_TYPE", "sp_nickname / sp_contact / sp_default_type（并按用户存 sp_nickname_<id> 等）",
                   "昵称、联系方式、默认发布类型；按当前用户 id 隔离，默认用户兼容旧 key"],
                  ["SP_THEME_MODE", "sp_theme_mode", "主题模式：system/light/dark"],
                  ["SP_RECENT_VIEWED", "sp_recent_viewed", "最近浏览 id JSON 数组（最多 10 条，新的在前）"],
                  ["SP_CHAT_HISTORY", "sp_chat_history", "聊天记录 JSON 数组（最多 20 条，含 role/content）"],
                  ["SP_AVATAR_PATH", "sp_avatar_path", "本地头像文件绝对路径（filesDir/avatar/avatar.jpg）"],
              ], widths=[5.6, 6.2, 4.2], font_size=8.6)

    # ---------- ④ 数据库设计 ----------
    doc.add_heading("④ 数据库设计", level=1)
    add_para(doc, "数据库文件 lostfound.db，当前 Constants.DB_VERSION = 4；DbHelper 继承 SQLiteOpenHelper 并使用单例，"
                  "onConfigure() 中调用 setForeignKeyConstraintsEnabled(true) 开启外键约束。数据库共 2 张表：user（用户）与 item（失物/招领信息）。")
    add_table(doc, "表 4-1 user 表结构",
              ["字段名", "类型", "约束/默认值", "说明"],
              [
                  ["id", "INTEGER", "PRIMARY KEY AUTOINCREMENT", "用户主键；种子用户 id=1 小黄同学、id=2 林同学"],
                  ["nickname", "TEXT", "—", "昵称，用于首页问候、详情发布者、设置/资料"],
                  ["contact", "TEXT", "—", "联系方式，用于发布默认值、联系TA、备份"],
                  ["account", "TEXT", "DEFAULT ''", "登录账号（v4 新增）；种子 xiaohuang / lin，账号唯一性由 registerUser 查询保证"],
                  ["password_hash", "TEXT", "DEFAULT ''", "SHA-256 密码哈希（v4 新增），不保存明文"],
              ], widths=[2.8, 2.0, 4.4, 6.8], font_size=9.0)

    add_table(doc, "表 4-2 item 表结构",
              ["字段名", "类型", "约束/默认值", "说明"],
              [
                  ["id", "INTEGER", "PRIMARY KEY AUTOINCREMENT", "信息主键；用于 EXTRA_ITEM_ID、最近浏览与备份"],
                  ["type", "TEXT", "—", "类型：lost（寻物）/ found（招领），Constants.TYPE_LOST/TYPE_FOUND"],
                  ["category", "TEXT", "—", "类别：证件 / 电子产品 / 书籍 / 生活用品 / 其他"],
                  ["title", "TEXT", "—", "标题（2~30 字校验），列表/详情/搜索展示"],
                  ["description", "TEXT", "—", "描述，搜索 LIKE 匹配字段，列表摘要最多 2 行"],
                  ["location", "TEXT", "—", "地点"],
                  ["contact", "TEXT", "—", "联系方式（联系TA 弹窗展示，列表做掩码摘要）"],
                  ["publish_time", "TEXT", "—", "发布时间字符串 yyyy-MM-dd HH:mm，新增时生成"],
                  ["status", "TEXT", "—", "状态：pending（待认领）/ resolved（已找回/已完成）"],
                  ["user_id", "INTEGER", "FOREIGN KEY(user_id) REFERENCES user(id)", "发布者，关联 user.id；决定本人/非本人权限与“我发布的”统计"],
                  ["photo_path", "TEXT", "DEFAULT ''", "物品照片本地绝对路径（v3 新增）；为空或文件丢失回退类别占位图"],
              ], widths=[2.6, 1.8, 5.0, 6.6], font_size=8.8)

    add_para(doc, "真实建表 DDL（摘自 DbHelper.CREATE_TABLE_USER / CREATE_TABLE_ITEM，字符串拼接后等价 SQL 如下；"
                  "最权威版本见第⑤章代码段 5-1 原始代码）：")
    ddl_text = [
        "CREATE TABLE user (",
        "  id INTEGER PRIMARY KEY AUTOINCREMENT,",
        "  nickname TEXT,",
        "  contact TEXT,",
        "  account TEXT DEFAULT '',",
        "  password_hash TEXT DEFAULT ''",
        ");",
        "CREATE TABLE item (",
        "  id INTEGER PRIMARY KEY AUTOINCREMENT,",
        "  type TEXT,",
        "  category TEXT,",
        "  title TEXT,",
        "  description TEXT,",
        "  location TEXT,",
        "  contact TEXT,",
        "  publish_time TEXT,",
        "  status TEXT,",
        "  user_id INTEGER,",
        "  photo_path TEXT DEFAULT '',",
        "  FOREIGN KEY(user_id) REFERENCES user(id)",
        ");",
    ]
    add_code_lines(doc, ddl_text)

    add_table(doc, "表 4-3 数据库版本与 onUpgrade 迁移路径",
              ["版本变化", "迁移内容", "数据保护方式"],
              [
                  ["v1 初始", "创建 user、item 表并插入种子用户/信息", "—"],
                  ["1 → 2", "migrateToV2()：确保 id=1 小黄同学、id=2 林同学存在；修正《数据结构》课本归属 id=1、校园卡归属 id=2，缺失种子信息补齐", "不删表；仅 UPDATE 归属与按标题判断后补插"],
                  ["2 → 3", "ALTER TABLE item ADD COLUMN photo_path TEXT DEFAULT ''", "增量加列，保留已有数据，旧记录默认空字符串"],
                  ["3 → 4", "ALTER TABLE user ADD COLUMN account TEXT DEFAULT ''；ALTER TABLE user ADD COLUMN password_hash TEXT DEFAULT ''；ensureSeedCredentials() 仅当 account 为空时补 xiaohuang/lin 与 123456 的 SHA-256 哈希", "不 drop 已有表，保留 item/user 数据与已注册账号"],
                  ["onOpen() 兜底", "ensureSeedPhotos()：复制 assets/seed_photos 三张照片到 filesDir/seed_photos（目标不存在才复制），仅当种子记录 photo_path 为空时回填绝对路径", "不覆盖用户上传照片；旧库无需卸载重装即可补全；异常时删除半成品不崩溃"],
              ], widths=[2.2, 9.0, 4.8], font_size=8.8)

    add_table(doc, "表 4-4 种子数据、默认账号与照片绑定",
              ["类型", "数据与对应关系"],
              [
                  ["种子用户", "id=1 小黄同学 / contact 13800000000 / account=xiaohuang / 密码 123456（SHA-256 存储）；"
                               "id=2 林同学 / contact 13900000000 / account=lin / 密码 123456（SHA-256 存储）"],
                  ["种子信息（userId=1 小黄同学）", "遗失一副蓝牙耳机（寻物·电子产品·待认领·2026-12-17 09:30）；"
                                                 "丢失《数据结构》课本（寻物·书籍·已找回·2026-12-15 14:05，绑定 seed_book.jpg）"],
                  ["种子信息（userId=2 林同学）", "捡到一张校园卡（招领·证件·待认领·2026-12-16 18:20，绑定 seed_card.jpg）；"
                                                 "捡到一串钥匙（招领·生活用品·待认领·2026-12-17 12:10，绑定 seed_keys.jpg）"],
                  ["照片映射（ensureSeedPhotos）", "“捡到一串钥匙”→“seed_keys.jpg”；“捡到一张校园卡”→“seed_card.jpg”；"
                                                   "“丢失《数据结构》课本”→“seed_book.jpg”；源路径 assets/seed_photos/，目标 filesDir/seed_photos/"],
                  ["权限演示设计", "小黄同学（id=1）拥有 2 条本人记录（含已找回），可演示编辑/标记/删除；林同学（id=2）记录用于演示 xiaohuang 登录时的非本人只读；切换 lin 登录则反之"],
              ], widths=[4.2, 11.8], font_size=8.8)

    # ---------- ⑤ 关键实现 ----------
    doc.add_heading("⑤ 关键实现", level=1)
    add_para(doc, "以下代码段全部由生成脚本直接从当前工程源文件按行抽取并校验（每段 ≤30 行），标注了文件、类、方法、"
                  "对应功能与截图编号，完整源码行号范围以当前工程为准。")
    for idx, spec in enumerate(SNIPPETS, 1):
        # 三级标题 5.x 只出现一次；add_code_block 不再重复生成裸标题
        doc.add_heading(f"5.{idx} {spec['title']}", level=3)
        add_code_block(doc, spec)

    # ---------- ⑥ 测试 ----------
    doc.add_heading("⑥ 测试", level=1)
    doc.add_heading("6.1 测试用例（正常 + 异常）", level=2)
    add_para(doc, "下表按模块列出正常与异常用例。由于当前截图尚未补齐，实际结果统一写为“待截图验证（按真实代码逻辑预期通过）”，"
                  "结论写“待验证”；截图补齐并人工复核后请在 Word 中按实际结果更新。代码静态检查与 assembleDebug 编译已通过。")
    test_rows = [
        ["T01", "空账号/空密码/密码不足 6 位登录", "LoginActivity 登录模式", "不输入或输入 5 位以上空值，点击登录", "输入框显示必填/长度错误，不发请求、不跳转", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T02", "错误账号或密码", "已注册账号 xiaohuang", "输入 xiaohuang / 000000 登录", "Toast“账号或密码错误”，停留登录页", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T03", "注册字段校验与重复账号", "LoginActivity 注册模式", "密码与确认密码不一致；或注册已存在账号 xiaohuang", "密码不一致提示；重复账号提示已存在，不新增用户", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T04", "种子账号登录成功", "首次启动未登录", "输入 xiaohuang / 123456 登录", "Toast 登录成功，进入主界面，显示小黄同学及本人 2 条统计", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T05", "新注册账号自动登录", "未登录", "注册新账号（密码≥6位、昵称/联系方式必填）", "创建用户并 SHA-256 入库，自动写会话进入主界面", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T06", "会话持久化（杀进程重启免登录）", "已登录", "杀掉应用进程后重新打开", "LoginActivity 检测 isLoggedIn() 直接跳 MainActivity", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T07", "退出登录清栈", "已登录", "设置页点退出登录并确认；随后按系统返回键", "清会话并以 NEW_TASK|CLEAR_TASK 跳登录页，按返回键无法回业务页", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T08", "首页统计与信息展示", "xiaohuang 登录", "查看问候卡、最近浏览、最新信息", "待认领 3 / 已找回 1 / 我发布的 2；最新 4 条含 3 张种子照片", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T09", "列表展示与最近浏览", "存在多条数据", "首页点卡片进详情再返回；查看最近浏览", "详情记录 id 且首页显示最近浏览 chip，最多 10 条", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T10", "关键词搜索与组合筛选", "列表页", "搜索“耳机”；再点类型“招领”、类别“证件”", "LIKE 标题/描述返回匹配；组合筛选结果一致，Chip 高亮", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T11", "搜索空状态", "列表页", "搜索“asdfgh”", "显示空状态文案“没有找到相关信息，换个关键词试试”", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T12", "新增必填与标题长度校验", "EditItemActivity 新增", "留空/标题 1 字点击保存", "TextInputLayout 显示错误并拦截保存，不写库", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T13", "入口类型锁定", "主界面", "点“寻物”入口进入发布页", "仅显示寻物类型按钮并提示“当前为寻物发布”，保存类型为 lost；招领入口同理", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T14", "编辑回显与类型锁定", "xiaohuang 登录，本人记录", "从详情/列表进入编辑，修改标题/描述并保存", "回填原数据与原照片；保存后广播刷新并通过 RESULT_OK 回传 extra_item_id，详情 reload", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T15", "物品照片选择、压缩、回显与移除", "新增/编辑页", "选择本地图片；保存；再次编辑点移除", "后台压缩至长边≤1080并保存 item_photos/item_<时间戳>.jpg，预览圆角显示；移除保存后 photo_path 置空、旧文件清理", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T16", "详情页大图与放大预览", "存在带照片记录", "进入详情点击大图", "黑色全屏 Dialog 展示 1440px 采样大图，点击关闭；无图 Toast 不崩溃", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T17", "非本人记录只读", "xiaohuang 登录，打开林同学记录", "查看按钮区；长按列表卡片；左滑", "详情隐藏编辑/删除/标记并显示提示；长按仅查看详情/联系TA；左滑 Toast 仅发布者可删除", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T18", "删除确认与取消", "本人记录", "点击删除后点取消；再点删除确认", "取消不删除；确认后删除、广播刷新、Toast", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T19", "左滑删除背景与松手回调", "列表页本人卡片", "向左滑动保持；松手后取消", "露出珊瑚橙底+删除图标文字；松手卡片复位并弹确认框；取消不删", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T20", "长按快捷菜单", "列表页", "长按本人/非本人卡片", "本人：编辑/标记/删除；非本人：查看详情/联系TA；已找回本人不显示标记项", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T21", "下拉刷新", "列表页顶部", "下拉释放", "重新按当前搜索/筛选查询并刷新，停止指示器并 Toast“已刷新”", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T22", "数据变更广播刷新", "打开列表页后由其他入口编辑/删除", "保存/删除后观察列表", "onStart 注册的接收器收到 ACTION_DATA_CHANGED 自动 reload；onStop 注销", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T23", "主题切换、深色适配与重启保持", "设置页", "切换浅色/深色/跟随系统；杀进程重启", "立即生效并写 sp_theme_mode；重启后 LostFoundApp 应用保存模式，无白底白字/黑底黑字", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T24", "设置持久化与个人资料", "设置页/ProfileActivity", "改默认类型、昵称、联系方式、头像并保存/重启", "写入 SP 与 user 表当前登录用户；首页/设置页 onResume 刷新头像昵称；账号切换不串号", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T25", "备份导出与导入确认", "有数据，设置页", "导出备份；再点导入备份", "生成 lostfound_backup_时间戳.json 并更新最近备份；导入前弹“导入将覆盖当前数据，确定继续吗？”", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T26", "备份异常与回滚", "无备份/损坏 JSON", "无备份点导入；或放入格式错误 JSON 导入", "Toast 明确提示未找到备份/格式错误，不崩溃；事务失败回滚旧数据不受损", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T27", "聊天助手规则与搜索联动", "ChatActivity", "点快捷“怎么发布”；问“有没有耳机”；输入“abc”", "分别返回发布指引、ItemDao 搜索前 3 条（标题｜类型｜地点｜状态）或未找到提示、兜底引导", "待截图验证（按代码逻辑预期通过）", "待验证"],
        ["T28", "聊天记录持久化与清空", "ChatActivity 已有对话", "退出重进；点击清空并确认", "保留最近 20 条；清空确认后界面与 sp_chat_history 清空并回到欢迎语", "待截图验证（按代码逻辑预期通过）", "待验证"],
    ]
    add_table(doc, "表 6-1 测试用例表", ["编号", "测试项", "前置条件", "步骤", "预期结果", "实际结果", "结论"],
              test_rows, widths=[1.0, 2.5, 2.4, 3.2, 4.3, 2.5, 1.1], font_size=7.8)

    doc.add_heading("6.2 问题记录与解决过程", level=2)
    add_table(doc, "表 6-2 开发过程中真实问题记录",
              ["编号", "现象", "原因分析", "解决措施", "验证/备注"],
              [
                  ["P1", "SP 主题 key 不一致：主题模式与设置页读取不同步，重启后主题可能丢失",
                   "早期 Constants 中 SP_THEME_MODE 写为 \"theme_mode\"，与 sp_ 前缀约定不一致且存在硬编码风险",
                   "统一改为 \"sp_theme_mode\"，全工程检索硬编码并在 SpUtils 中只通过 Constants.SP_THEME_MODE 访问，LostFoundApp 启动统一应用",
                   "深浅切换、重启保持正常（由代码与截图 24 验证）"],
                  ["P2", "非本人发布的记录也能进入编辑/删除，权限演示失效",
                   "早期编辑页/列表操作未校验发布者；种子数据发布者归属也不清晰",
                   "新增 SpUtils.getCurrentUserId()/isCurrentUserItem()；详情隐藏按钮并加操作守卫；列表长按/左滑区分身份；DbHelper 升级到 v2 修正种子归属",
                   "xiaohuang 访问林同学记录只读；DB 版本升级迁移保留旧数据"],
                  ["P3", "EdgeToEdge 下顶部标题被状态栏压住、底部被手势条遮挡，二级页面缺少返回入口",
                   "使用全屏/EdgeToEdge 后未消费 WindowInsets；部分二级页仅靠系统返回",
                   "主界面/列表/详情/编辑/登录统一用 WindowInsetsCompat.Type.systemBars() 设置顶部 padding、底部导航或 RecyclerView 底部 padding；5 个二级页统一标题栏 + 显式返回按钮",
                   "各页标题/返回按钮完整可见，列表末条不被裁切"],
                  ["P4", "列表不能顺畅滚动/卡片被裁，首页右下角“+ 发布”FAB 遮挡小助手与最新信息卡片",
                   "布局高度约束不当、RecyclerView 缺少底部安全留白；FAB 悬浮覆盖滚动内容",
                   "列表页固定头部 + SwipeRefreshLayout(weight=1) 单子 View RecyclerView，clipToPadding=false 与底部 padding；首页将 FAB 改为独立 publish_bar 占位在底部导航上方，scroll_view 约束到 publish_bar 顶部并增加 96dp 底部 padding",
                   "首页截图 04/05 与列表截图 06 可见无遮挡"],
                  ["P5", "首页“寻物/招领”入口进入发布页后仍可切换类型，编辑已有记录也可改类型",
                   "发布页早期只设置默认类型，没有入口锁定概念",
                   "新增 EXTRA_PRESET_TYPE 与 EXTRA_TYPE_LOCKED；锁定后隐藏另一类型按钮并显示提示，保存强制使用 lockedType；编辑模式锁定原类型",
                   "入口与编辑类型锁定生效（测试 T13/T14）"],
                  ["P6", "Android Studio 编译报 :app:dexBuilderDebug FileNotFoundException（缺少 R.jar / processDebugResources 失败）",
                   "IDE 守护进程复用配置缓存，而中间产物 R.jar 被清理/未重建导致增量状态不一致",
                   "清理 .gradle/configuration-cache 与 build 中间产物并全量重建；在 gradle.properties 设置 org.gradle.configuration-cache=false",
                   "重新执行 assembleDebug BUILD SUCCESSFUL（33 tasks）"],
                  ["P7", "模拟器启动后应用及系统设置页黑屏，仅桌面正常；误以为应用崩溃",
                   "API 37 模拟器镜像 uwb/nfc HAL 崩溃循环、快照/图形渲染异常；adb 显示 LoginActivity 已 Displayed 且控件树存在、无 FATAL",
                   "结束旧模拟器、清理 AVD 锁文件与损坏数据，以 -wipe-data -no-snapshot-load -gpu swiftshader_indirect 冷启动，并重新安装验证；确认系统设置同样黑屏为模拟器问题",
                   "冷启动后登录页、主界面与种子照片均正常显示"],
                  ["P8", "深色模式下问候卡大面积亮黄底刺眼、部分输入框/标签对比度不足",
                   "浅色主题色被直接复用；深色资源未单独定义问候卡渐变与文字色",
                   "values-night/colors.xml 将问候卡改为深琥珀渐变 #5E4516→#8F6620 + 浅色文字；标签文字统一 color_on_primary；输入框显式 textColor 与 bg 背景；状态栏/导航栏图标明暗标志适配",
                   "截图 23 验证深色可读性"],
              ], widths=[1.0, 3.5, 4.0, 5.5, 2.0], font_size=8.2)

    # ---------- ⑦ 运行界面截图 ----------
    doc.add_heading("⑦ 运行界面截图", level=1)
    found_files = {}
    missing = []
    warnings = []
    for spec in SCREENSHOTS:
        f = find_screenshot(spec)
        if spec.get("applicable", True) and f is None:
            missing.append(spec)
        if f is not None:
            found_files[spec["num"]] = f
            # 简单校验像素尺寸
            try:
                from docx.image.image import Image as DocxImage
                im = DocxImage.from_file(str(f))
                if max(im.px_width, im.px_height) < 1280:
                    warnings.append(f"截图 {spec['num']:02d} 长边仅 {max(im.px_width, im.px_height)}px，低于 1280px 要求：{f.name}")
            except Exception:
                warnings.append(f"截图 {spec['num']:02d} 无法读取像素尺寸：{f.name}")
    if found_files:
        add_para(doc, f"本次生成时已检测到 {len(found_files)} 张截图并自动嵌入；其余 {len(missing)} 张仍为占位框。"
                      "请按 screenshots 目录补齐后重新运行脚本。")
    else:
        add_para(doc, "当前尚未提供运行截图，以下 01~29 号均为清晰占位框（27 号为 Service 不适用说明）。"
                      "请按 report/截图拍摄清单.md 逐张拍摄，命名为“学号_姓名_截图NN_页面名.png”（长边≥1280px），"
                      "放入工程 screenshots/ 目录后重新运行 report/generate_report.py，脚本会自动替换占位并嵌入图片。")
    if warnings:
        for w in warnings:
            p = doc.add_paragraph(style="CodeNote")
            r = p.add_run("【图片校验警告】" + w)
            set_run_font(r, FONT_CN_BODY, color=RGBColor(0xB0, 0x4A, 0x2A))
    for spec in SCREENSHOTS:
        add_screenshot_entry(doc, spec, found_files.get(spec["num"]))

    # ---------- ⑧ 心得与总结 ----------
    doc.add_heading("⑧ 心得与总结", level=1)
    reflection = [
        "这次期末项目让我第一次把课堂上的零散知识点真正组织成一个能运行、能演示、也能被别人审阅的完整应用。"
        "项目从数据层开始：DbHelper 使用 SQLiteOpenHelper 管两张表，后面为了加入物品照片、登录账号和密码哈希，"
        "数据库从 v1 一步步升级到 v4。我刻意没有 drop 表重建，而是用 onUpgrade 按版本逐级 ALTER TABLE、"
        "补种子数据和默认凭据，这让我理解了“数据库升级”不仅是写一条 SQL，更要考虑旧数据、旧备份和用户已上传照片的兼容性。"
        "例如种子照片采用 assets → filesDir 复制并在 onOpen 中只回填空 photo_path，既让旧模拟器无需卸载重装，也不会覆盖用户自己选的照片。",
        "第二点体会是“状态一致”比“功能堆叠”更难。列表、首页、详情、设置页都会修改数据，我使用 ACTION_DATA_CHANGED 广播配合 "
        "onStart/onStop 动态注册和 onResume 刷新，让编辑、删除、标记、备份导入后界面保持一致；同时用 setResult 回传 EXTRA_ITEM_ID "
        "解决了详情页从编辑页返回后的即时刷新。权限方面，最初只做了页面跳转，直到演示时发现“非本人也能编辑”，才补上 "
        "SpUtils.getCurrentUserId() 与 isCurrentUserItem()，并在详情页按钮显隐、列表菜单、左滑删除和编辑入口都加上发布者守卫；"
        "这件事让我意识到安全与权限不能只依靠界面隐藏，关键入口还要二次判断。",
        "第三点是对用户体验与工程细节的重视。EdgeToEdge 下状态栏会压住标题、手势条会挡住底部导航和列表末条卡片，需要用 WindowInsets "
        "逐页处理；首页 FAB 遮挡卡片，最终通过独立 publish_bar 占位而不是简单加 padding 解决；图片从相册选择时不申请危险权限，"
        "而是用 GetContent 读取 Uri 后在后台线程用 inSampleSize 采样并压缩到 1080px 以内，避免 OOM；深色模式也不是简单反色，"
        "而是单独定义 values-night 颜色，避免大面积亮黄底与白底白字。聊天助手坚持本地规则与 ItemDao 搜索联动，既满足演示又能离线运行。",
        "最后，预审要求所有成果都能在文档和图片里被核对。为此我把代码段全部从真实源文件抽取并限制在 30 行以内，"
        "给截图编号、目标文件名和“本图证明什么”写成可执行的清单，并用脚本实现“缺图显示占位、补图自动嵌入”。"
        "这种把工程成果转化为可读、可核对材料的习惯，不仅对课程设计有用，在以后团队协作和真实项目交付中同样重要："
        "文档要能说清实现边界，代码要能对应需求，未实现的 Service、未做的 ContentProvider 应如实标注而不是虚报。",
    ]
    for para in reflection:
        add_para(doc, para)

    doc.add_heading("8.1 指导书思考题回答（2 题）", level=2)
    add_para(doc, "思考题 1：本项目中显式 Intent 与隐式 Intent 分别用在什么场景？如果新增页要被其他模块复用，Intent 设计应如何解耦？", bold=True)
    add_para(doc, "本项目全部业务页面跳转（LoginActivity→MainActivity、MainActivity→EditItemActivity/ItemListActivity/ChatActivity/SettingsActivity、"
                  "ItemListActivity→ItemDetailActivity/EditItemActivity 等）均使用显式 Intent，因为目标类在同一应用内、需要明确传入 "
                  "extra_item_id、extra_preset_type、extra_type_locked、extra_filter_type 等参数，且部分页面需要 setResult 回传与 ActivityResultLauncher。"
                  "隐式 Intent 主要用于系统图片选择器：ActivityResultContracts.GetContent() 以 image/* 让系统弹出选择器并返回 Uri，"
                  "应用不关心具体相册实现，也不需要申请存储权限。若新增页要被其他模块复用，应把“页面入参/出参”抽成常量或契约："
                  "例如在 Constants 统一 extra 名称，封装 EditItemActivity.launch(context, itemId, presetType, locked) 之类静态方法，"
                  "对外暴露结果契约（RESULT_OK + extra_item_id），调用方只依赖接口而不关心内部字段；跨模块/外部应用时再考虑隐式 action + "
                  "Intent Filter 或 Deep Link，并做好参数校验与 exported 权限控制。")
    add_para(doc, "思考题 2：数据库数据发生变化后，直接调用适配器 notifyDataSetChanged 与通过广播通知刷新各有什么优缺点？什么情况下必须使用广播？", bold=True)
    add_para(doc, "直接 notifyDataSetChanged/notifyItemChanged 的优点是同步、开销小、时序简单，适合当前页面内部自己完成增删改后立即刷新；"
                  "缺点是与数据源强耦合、容易忘记同步其他已显示的页面，而且如果后台或另一个 Activity 修改了数据，当前列表无法感知。"
                  "本项目采用 ACTION_DATA_CHANGED 广播，优点是“一处修改、多处刷新”：EditItemActivity 保存、详情删除/标记、备份导入等发送广播后，"
                  "ItemListActivity 在 onStart 注册的接收器会自动重新查询；配合 onResume 刷新首页统计，保证跨页面一致，同时用 setPackage 与 "
                  "RECEIVER_NOT_EXPORTED 限制范围。缺点是广播异步、需要成对注册/注销（在 onStop 注销避免泄漏），若在 onStart 前发送可能错过，"
                  "因此仍需 onStart/onResume 主动加载兜底。当数据由后台 Service、BroadcastReceiver、其他 Activity 或多个页面共享修改，"
                  "且当前页面不在前台/无法直接拿到适配器引用时，就必须使用广播（或 ContentObserver/观察者机制）通知刷新。")

    # ---------- ⑨ 预审自检表 ----------
    doc.add_heading("⑨ 预审自检表", level=1)
    add_para(doc, "按指导书附录逐项自查；“通过”表示当前文档/代码已满足；“待确认”表示依赖真实姓名学号替换、截图补齐或最终打包后确认。")
    checklist_rows = [
        ["1", "报告是可编辑的 .docx，文字可被正常选中与复制", "通过（由 python-docx 生成，非图片/文本框）"],
        ["2", "报告八个章节齐全，编号连续", "通过（①~⑨齐全，含指导书要求的①~⑧章及⑨预审自检）"],
        ["3", "需求功能 ≥ 6 条，且每条在正文中有对应说明", "通过（表 2-1 共 12 条功能 + 1 条未实现说明）"],
        ["4", "模块图、页面跳转图已内嵌且清晰", "通过（表 3-1 模块划分 + 表 3-2 跳转表 + 结构化跳转示意；如需图形版可后续替换）"],
        ["5", "数据库表结构、DDL、主外键说明齐全", "通过（表 4-1/4-2、真实 DDL、外键 user_id→user.id、v1~v4 迁移与种子数据）"],
        ["6", "关键实现代码 ≥ 5 段，每段 ≤ 30 行并注明文件与类", "通过（脚本抽取 20 段真实代码并校验均 ≤30 行）"],
        ["7", "运行界面截图 ≥ 8 张，长边 ≥ 1280 像素，命名规范", "待确认（当前 01~26、28、29 为占位；截图补齐后由脚本校验尺寸并嵌入；27 不适用）"],
        ["8", "每张截图下方都有“本图证明什么”的文字说明", "待确认（脚本已为每张生成占位说明与嵌图后的图注，待补图核实）"],
        ["9", "截图编号与正文引用一一对应，无断号", "通过（01~29 连续，27 标注 Service 不适用；正文代码段/测试引用编号保持一致）"],
        ["10", "测试用例表包含正常与异常两类用例", "通过（表 6-1 共 28 条，覆盖登录异常、校验、权限、删除取消、备份异常等）"],
        ["11", "问题记录至少两条，写清现象、原因与解决过程", "通过（表 6-2 记录 P1~P8 共 8 条真实问题）"],
        ["12", "心得不少于 200 字且是自己的表述", "通过（第⑧章约 900 字，结合实际开发过程；提交前请按本人表达再润色）"],
        ["13", "源码包已删除 build/ 与 .gradle/ 目录，可解压", "待确认（提交前打包 学号_姓名_工程源码.zip 时删除 build/ 与 .gradle/）"],
        ["14", "工程内含 README.md，说明环境、步骤与模块", "待确认（当前工程根目录未发现 README.md，提交前需补充）"],
        ["15", "版权说明含姓名与学号", "待确认（当前 strings.xml settings_about_developer 为“开发者：姓名 学号：你的学号”，需替换真实信息并重新截图 29）"],
    ]
    add_table(doc, "表 9-1 预审自检表（对照指导书附录）", ["序号", "自查项", "当前状态/说明"],
              checklist_rows, widths=[1.2, 8.2, 6.6], font_size=8.8)

    doc.add_heading("9.1 S1~S6 提交物核对清单", level=2)
    add_table(doc, "表 9-2 S1~S6 提交物核对",
              ["编号", "提交物", "命名/格式要求", "当前状态与待办"],
              [
                  ["S1", "实验报告 .docx", "学号_姓名_实验报告.docx（可编辑，非扫描件）",
                   f"已生成：report/{OUTPUT_DOCX.name}；需替换脚本/文档中姓名学号、补齐截图后重新运行脚本"],
                  ["S2", "运行界面截图", "学号_姓名_截图NN_页面名.png，长边≥1280，编号与正文一致",
                   "待补：按 report/截图拍摄清单.md 拍摄 01~26、28、29（27 不适用），放 screenshots/ 后重跑脚本"],
                  ["S3", "核心代码清单", "并入 S1，每段≤30行并注明文件与类",
                   "已并入第⑤章 20 段真实代码，由脚本抽取并校验行数"],
                  ["S4", "工程源码 ZIP", "学号_姓名_工程源码.zip；删除 build/、.gradle/；含 README.md",
                   "待办：补 README.md（环境、编译运行步骤、模块说明）后删除 build/ 与 .gradle/ 打包"],
                  ["S5", "安装包 APK", "学号_姓名.apk，与提交源码一致",
                   "当前已有 app/build/outputs/apk/debug/app-debug.apk（assembleDebug 通过）；提交前复制重命名为 学号_姓名.apk 并确认与源码一致"],
                  ["S6", "开发过程记录", "Git 提交历史截图或版本时间线",
                   "待补：若使用 Git，请截取 git log / 提交历史图并放入 screenshots/ 或附在报告；若未使用 Git，建议补充阶段备份时间线说明"],
              ], widths=[1.1, 2.5, 5.0, 7.4], font_size=8.6)

    fixes = self_check_and_fix(doc)
    try:
        doc.save(OUTPUT_DOCX)
    except PermissionError:
        # 当前报告正被 Word/WPS/预览器打开时会锁文件；先输出到同目录备份名，关闭预览后重跑即可覆盖正式文件
        OUTPUT_DOCX_FALLBACK = OUTPUT_DOCX.with_name(OUTPUT_DOCX.stem + "_新排版.docx")
        doc.save(OUTPUT_DOCX_FALLBACK)
        print(f"  [提示] 正式文件被占用，已先输出到：{OUTPUT_DOCX_FALLBACK}")
        print(f"         关闭预览/Word 后重新运行脚本即可覆盖：{OUTPUT_DOCX}")
    return doc, found_files, missing, warnings, fixes


def write_checklist_md(found_files: Dict[int, Path], warnings: List[str]):
    lines = [
        f"# 截图拍摄清单（{PROJECT} · {TOPIC}）",
        "",
        "- 目标目录：`D:\\workspace\\LostFound\\screenshots\\`",
        "- 文件命名：`学号_姓名_截图NN_页面名.png`（不含空格与特殊符号；当前占位前缀为 `学号_姓名`）",
        "- 图片要求：PNG/JPG，长边 ≥ 1280 像素，界面完整清晰，建议模拟器截图后用画图/预览另存为 PNG。",
        "- 拍摄完成后：把图片放入 `screenshots/`，再运行 `python report\\generate_report.py`，脚本会自动替换占位并嵌入 Word。",
        "- 初始账号：`xiaohuang / 123456`（小黄同学，id=1）；`lin / 123456`（林同学，id=2）。",
        "- 编号 27 为“待认领提醒 Service”，当前工程未实现 Service，**无需拍摄**，报告中已标为不适用。",
        "",
        "| 编号 | 目标文件名 | 页面/入口 | 操作步骤 | 本图证明什么 | 长边要求 | 当前状态 |",
        "|---|---|---|---|---|---|---|",
    ]
    for s in SCREENSHOTS:
        fname = f"{FILE_STUDENT_ID}_{FILE_STUDENT_NAME}_截图{s['num']:02d}_{s['short']}.png"
        status = "不适用（无需拍摄）" if not s.get("applicable", True) else (
            f"已检测到：{found_files[s['num']].name}" if s["num"] in found_files else "缺失（占位）")
        steps = s["steps"].replace("|", "｜")
        proof = s["proof"].replace("|", "｜")
        lines.append(f"| {s['num']:02d} | `{fname}` | {s['page']} | {steps} | {proof} | ≥1280px | {status} |")
    if warnings:
        lines += ["", "## 图片校验警告", ""] + [f"- {w}" for w in warnings]
    lines += [
        "",
        "## 建议拍摄顺序",
        "",
        "1. 先截登录/注册/会话/退出：01 → 02 → 03 → 07（退出登录可补拍，报告 21 附近说明）",
        "2. 首页与列表：04 → 05 → 06 → 07 → 08 → 20",
        "3. 新增/照片/编辑闭环：09 → 10 → 11 → 14 → 15",
        "4. 详情/删除/权限演示：12 → 13 → 15 → 16 → 17 → 18 → 19（建议先导出备份或新建测试记录）",
        "5. 设置/资料/主题/备份：21 → 22 → 23 → 24 → 25 → 26 → 29（29 先替换姓名学号）",
        "6. 聊天助手：28；27 不适用不拍",
        "7. 截图放齐后运行：`cd D:\\workspace\\LostFound; python report\\generate_report.py`",
    ]
    CHECKLIST_MD.write_text("\n".join(lines) + "\n", encoding="utf-8")


def write_todo_md(found_files: Dict[int, Path], missing: List[Dict], warnings: List[str]):
    missing_names = [f"{FILE_STUDENT_ID}_{FILE_STUDENT_NAME}_截图{s['num']:02d}_{s['short']}.png" for s in missing]
    lines = [
        f"# 报告自检与待办（{PROJECT}）",
        "",
        "## 一、已读取的真实工程文件",
        "",
        "- `AndroidManifest.xml`（LoginActivity 为唯一 LAUNCHER；8 个 Activity；无 `<uses-permission>`；无 `<service>` 声明）",
        "- `app/build.gradle.kts`、`gradle/libs.versions.toml`、`gradle/wrapper/gradle-wrapper.properties`、`settings.gradle.kts`",
        "- `res/values` 与 `res/values-night` 的 colors/themes/styles/strings，布局 activity_main、activity_login、activity_list、activity_detail、activity_edit、activity_settings、activity_profile、activity_chat、item_latest_row、item_list_card、item_chip 等",
        "- `MainActivity`、`LoginActivity`、`ItemListActivity`、`EditItemActivity`、`ItemDetailActivity`、`SettingsActivity`、`ProfileActivity`、`ChatActivity`",
        "- `LostFoundApp`、`model/Item`、`model/User`、`db/DbHelper`、`dao/ItemDao`、`dao/UserDao`",
        "- `util/Constants`、`SpUtils`、`PasswordUtils`、`ImageUtils`、`AvatarUtils`、`BackupManager`、`ChatRuleEngine`",
        "- `adapter/ItemAdapter`、`ChatAdapter`、菜单 `menu_item_actions.xml`、`assets/seed_photos/` 三张 JPG",
        "",
        "## 二、已写入报告的关键代码段（均由脚本从真实源文件抽取并校验 ≤30 行）",
        "",
        "| 序号 | 文件 | 类 | 方法 | 行范围 | 行数 | 对应截图/表 |",
        "|---|---|---|---|---|---|---|",
    ]
    for i, spec in enumerate(SNIPPETS, 1):
        code = extract_code(spec)
        lines.append(f"| 5.{i} | `{spec['rel']}` | {spec['cls']} | {spec['method']} | {spec['start']}-{spec['end']} | {len(code)} | {spec['shots']} |")
    lines += [
        "",
        "## 三、未实现 / 与之前规划不一致的项（报告已如实标注，未虚报）",
        "",
        "- **Service / ReminderService 未实现**：工程无 Service 子类，Manifest 无 `<service>`；截图 27 标为“不适用”；综合机制按“广播机制正常”满足（指导书：Service 或广播其一正常 5 分，两者皆有 10 分）。",
        "- **SeedPhotoHelper 不存在**：种子照片复制与 photo_path 回填实际位于 `DbHelper.ensureSeedPhotos()`（onOpen 调用），报告按真实实现描述。",
        "- **Content Provider、网络 JSON、录音/相机拍照未实现**：项目离线本地运行，不申报选做②③与⑦（⑦仅实现相册选图+压缩保存，不按满分项主张）。",
        "- **ItemListActivity 支持 extra_filter_type，但当前 MainActivity 各入口未传该参数**：从首页进入列表默认“全部”；如需演示按类型预选可从 adb 或后续入口补充传参。",
        "- **ExampleUnitTest / ExampleInstrumentedTest 为模板默认测试**：工程无自动化单测/UI 测试用例代码，测试主要依靠手工用例与截图。",
        "",
        "## 四、必须统一替换的姓名 / 学号",
        "",
        "1. 修改 `report/generate_report.py` 顶部常量：`FILE_STUDENT_ID = \"学号\"`、`FILE_STUDENT_NAME = \"姓名\"`、`DEV_NAME = \"你的姓名\"`、`DEV_ID = \"你的学号\"`；重新运行脚本生成正确命名的 docx。",
        "2. 修改 `app/src/main/res/values/strings.xml` 中 `settings_about_developer`（当前：`开发者：姓名 学号：你的学号`）为真实姓名学号，重新编译安装并截图 29。",
        "3. 截图文件名前缀与报告、源码 ZIP、APK 命名统一为真实 `学号_姓名`。",
        "",
        "## 五、截图缺失清单（脚本本次检测结果）",
        "",
        f"- 已检测并嵌入：{len(found_files)} 张" + (("：" + "、".join(f"{n:02d}" for n in sorted(found_files))) if found_files else ""),
        f"- 仍缺失占位：{len(missing)} 张（编号 27 不适用，无需拍摄）",
    ]
    for name in missing_names:
        lines.append(f"  - `screenshots/{name}`")
    if warnings:
        lines += ["", "### 图片校验警告", ""] + [f"- {w}" for w in warnings]
    lines += [
        "",
        "## 六、打包 / APK / Git 截图提醒",
        "",
        "- **README.md**：项目根目录当前未发现 README.md，需补充开发环境（JDK 17、Gradle 9.5、compileSdk 37、minSdk 24）、编译运行步骤、默认账号 `xiaohuang/123456`、`lin/123456`、各模块说明。",
        "- **源码 ZIP（S4）**：打包为 `学号_姓名_工程源码.zip` 前删除各模块 `build/` 与根目录 `.gradle/`；确认 `report/`（及 screenshots 如需）与 `app/` 可正常解压。",
        "- **APK（S5）**：当前已通过 `assembleDebug`，产物在 `app/build/outputs/apk/debug/app-debug.apk`；提交前复制为 `学号_姓名.apk` 并保证与提交源码同版本。",
        "- **Git 提交历史（S6）**：建议用 `git log --oneline --graph` 或 Android Studio Git Log 截图保存；若未使用 Git，至少在报告第⑨章说明版本时间线。",
        "- **最终提交前**：重新运行 `assembleDebug` 确保编译通过；补齐截图后重跑 `generate_report.py`；检查 Word 无“【待补截图】”占位、Word 表格可编辑、代码段 ≤30 行；检查设置页关于卡片含真实姓名学号。",
        "",
        "## 七、重新生成与校验命令",
        "",
        "```powershell",
        "cd D:\\workspace\\LostFound",
        "python report\\generate_report.py",
        ".\\gradlew.bat :app:assembleDebug --no-daemon --console=plain",
        "```",
    ]
    TODO_MD.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main():
    # 先校验所有代码段（失败时不生成半成品文档）
    for spec in SNIPPETS:
        extract_code(spec)

    doc, found_files, missing, warnings, fixes = build_document()
    write_checklist_md(found_files, warnings)
    write_todo_md(found_files, missing, warnings)

    print("生成完成：")
    print(f"  Word 报告：{OUTPUT_DOCX}")
    print(f"  截图清单：{CHECKLIST_MD}")
    print(f"  自检待办：{TODO_MD}")
    print(f"  代码段数量：{len(SNIPPETS)}（全部已校验 ≤30 行）")
    print(f"  已嵌入截图：{len(found_files)} 张；缺失占位：{len(missing)} 张（27 不适用）")
    print(f"  排版自检修复：{'; '.join(fixes) if fixes else '无需额外修复，全部通过'}")
    for s in missing:
        print(f"    - 缺失 {s['num']:02d} {s['short']}")
    for w in warnings:
        print(f"  [警告] {w}")


if __name__ == "__main__":
    main()
