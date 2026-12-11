package com.sal_fish.visual_set_edit.gui;

import com.sal_fish.visual_set_edit.data.Preset;
import com.sal_fish.visual_set_edit.lang.TextValue;
import com.sal_fish.visual_set_edit.lang.VseLang;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.Map;

/**
 * 背景故事（tooltip 上方那段文字）编辑屏。
 * <p>
 * 一块多行文本框，顶部「纯文本 / 本地化」切换；本地化时右侧出现语言下拉。
 * 编辑在草稿上做，保存才写回套装，返回会把 pending 译文一起回滚。
 */
public class TooltipEditScreen extends Screen {
    private static final int MARGIN = 20;
    private static final int ROW = 20;
    private static final int SPACING = 2;
    /** 顶部模式按钮行 */
    private static final int MODE_Y = 40;
    /** 文本框起始行 */
    private static final int AREA_Y = MODE_Y + ROW + 4;

    private static final String[] COLOR_CODES = {
            "§0", "§1", "§2", "§3", "§4", "§5", "§6", "§7",
            "§8", "§9", "§a", "§b", "§c", "§d", "§e", "§f"
    };
    private static final ChatFormatting[] COLOR_FORMATS = {
            ChatFormatting.BLACK, ChatFormatting.DARK_BLUE, ChatFormatting.DARK_GREEN,
            ChatFormatting.DARK_AQUA, ChatFormatting.DARK_RED, ChatFormatting.DARK_PURPLE,
            ChatFormatting.GOLD, ChatFormatting.GRAY, ChatFormatting.DARK_GRAY,
            ChatFormatting.BLUE, ChatFormatting.GREEN, ChatFormatting.AQUA,
            ChatFormatting.RED, ChatFormatting.LIGHT_PURPLE, ChatFormatting.YELLOW,
            ChatFormatting.WHITE
    };
    private static final String[] FORMAT_CODES = {"§l", "§o", "§n", "§m", "§r"};
    private static final String[] FORMAT_KEYS = {
            "visual_set_edit.gui.format.bold",
            "visual_set_edit.gui.format.italic",
            "visual_set_edit.gui.format.underline",
            "visual_set_edit.gui.format.strikethrough",
            "visual_set_edit.gui.format.reset"
    };

    private final Preset preset;
    private final Screen parent;
    /** 编辑期草稿：保存才写回套装，返回直接丢掉 */
    private final TextValue draft;
    private final Map<String, Map<String, String>> pendingSnapshot;

    private LocalizedTextField field;
    private TextArea area;
    private EditBox hexColorInput;
    private boolean saved;
    /** 插颜色/格式码后把焦点还给文本框，否则接着打字进不去 */
    private boolean refocusArea;

    public TooltipEditScreen(Preset preset, Screen parent) {
        super(Component.translatable("visual_set_edit.gui.custom_text.edit.title"));
        this.preset = preset;
        this.parent = parent;
        this.draft = TextValue.of(preset.backgroundStory());
        this.pendingSnapshot = VseLang.snapshotPending();
    }

    @Override
    protected void init() {
        int contentW = width - MARGIN * 2;

        // 底部按钮行从屏幕底往上排：保存 / 格式 / Hex / 颜色
        int saveY = height - 26;
        int formatY = saveY - 24;
        int hexY = formatY - 24;
        int perRow = Math.max(1, (contentW + SPACING) / (ROW + SPACING));
        int colorRows = (COLOR_CODES.length + perRow - 1) / perRow;
        int colorBlockH = colorRows * (ROW + SPACING) - SPACING;
        int colorY = hexY - 6 - colorBlockH;

        int areaH = Math.max(40, colorY - 8 - AREA_Y);

        if (field == null) {
            field = LocalizedTextField.stacked(this::addRenderableWidget, draft, "story",
                    Component.translatable("visual_set_edit.gui.custom_text.edit.content"));
        }
        field.buildStacked(font, MARGIN, MODE_Y, contentW, areaH);
        area = field.area();

        // 颜色按钮：显示带颜色的方块
        int x = MARGIN;
        int y = colorY;
        for (int i = 0; i < COLOR_CODES.length; i++) {
            final String code = COLOR_CODES[i];
            Component label = Component.literal("■").withStyle(COLOR_FORMATS[i]);
            addRenderableWidget(Button.builder(label, btn -> insert(code)).pos(x, y).size(ROW, ROW).build());
            x += ROW + SPACING;
            if (x + ROW > width - MARGIN) {
                x = MARGIN;
                y += ROW + SPACING;
            }
        }

        // Hex 颜色输入与插入
        addRenderableWidget(new StringWidget(MARGIN, hexY, 100, ROW,
                Component.translatable("visual_set_edit.gui.custom_text.hex_color"), font));
        hexColorInput = new EditBox(font, MARGIN + 105, hexY, 60, ROW,
                Component.translatable("visual_set_edit.gui.custom_text.hex_color"));
        hexColorInput.setMaxLength(6); // 只输入 RRGGBB
        hexColorInput.setValue("FF5500");
        addRenderableWidget(hexColorInput);

        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.custom_text.insert"),
                btn -> insert(readHex())).pos(MARGIN + 170, hexY).size(50, ROW).build());

        // 格式按钮
        int formatBtnWidth = 50;
        x = MARGIN;
        for (int i = 0; i < FORMAT_CODES.length; i++) {
            final String code = FORMAT_CODES[i];
            Component label = Component.translatable(FORMAT_KEYS[i]);
            addRenderableWidget(Button.builder(label, btn -> insert(code))
                    .pos(x, formatY).size(formatBtnWidth, ROW).build());
            x += formatBtnWidth + SPACING;
        }

        // 清除格式
        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.format.clear"),
                btn -> clearFormats()).pos(width - MARGIN - 60, formatY).size(60, ROW).build());

        // 保存与返回
        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.save"),
                btn -> {
                    field.commit();
                    draft.applyTo(preset.backgroundStory());
                    saved = true;
                    if (minecraft != null) minecraft.setScreen(parent);
                }).pos(width / 2 - 105, saveY).size(100, ROW).build());

        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.back"),
                btn -> {
                    rollback();
                    if (minecraft != null) minecraft.setScreen(parent);
                }).pos(width / 2 + 5, saveY).size(100, ROW).build());
    }

    /** §x§R§R§G§G§B§B 格式的十六进制颜色码；没输满 6 位就不插 */
    private String readHex() {
        String hex = hexColorInput.getValue().trim().toUpperCase(Locale.ROOT);
        if (hex.length() != 6) return "";
        StringBuilder sb = new StringBuilder("§x");
        for (char c : hex.toCharArray()) {
            sb.append('§').append(c);
        }
        return sb.toString();
    }

    // 插到选区开头：选中一段再点颜色，颜色码套在选中文字前面
    private void insert(String code) {
        refocusArea = true;
        if (area == null || code == null || code.isEmpty()) return;
        area.insertAtSelectionStart(code);
    }

    // 只清格式码；hex 码整段一起清，避免留下孤儿的 §x
    private void clearFormats() {
        if (area == null) return;
        area.setValue(area.getValue().replaceAll("§x(§[0-9a-fA-F]){6}|§[0-9a-fk-or]", ""));
        refocusArea = true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean handled = super.mouseReleased(mouseX, mouseY, button);
        // 按钮点击会把焦点抢走，这里再还给文本框
        if (refocusArea && area != null) {
            refocusArea = false;
            setFocused(area);
        }
        return handled;
    }

    @Override
    public void tick() {
        if (hexColorInput != null) hexColorInput.tick();
    }

    @Override
    public void render(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partial);
        graphics.drawCenteredString(font, Component.translatable("visual_set_edit.gui.custom_text.edit.title"),
                width / 2, 10, 0xFFFFFF);
    }

    // 取消：草稿本来就没写回套装，pending 里的半截译文也要一起撤掉
    private void rollback() {
        if (!saved) VseLang.restorePending(pendingSnapshot);
    }

    @Override
    public void onClose() {
        rollback();
        if (minecraft != null) minecraft.setScreen(parent);
    }
}
