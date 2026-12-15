package com.sal_fish.visual_set_edit.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 多行文本编辑框：§ 按字面量显示（不解析成样式），宽度按字面量计算。
 * <p>
 * 内容变化会通知 responder，跟 EditBox.setResponder 一个语义，
 * 这样上层（LocalizedTextField）的草稿能实时跟上，界面重建不丢输入。
 */
public class TextArea extends AbstractWidget implements LocalizedTextField.Editor {
    private static final int LINE_H = 9;
    private static final int PADDING = 4;
    private static final int SCROLLBAR_W = 4;
    private static final int TEXT_COLOR = 0xFFE0E0E0;
    private static final int CURSOR_COLOR = 0xFFD0D0D0;
    private static final int BORDER_COLOR = 0xFFA0A0A0;
    private static final int BORDER_FOCUSED_COLOR = 0xFFFFFFFF;
    private static final int BACKGROUND_COLOR = 0xFF000000;
    private static final int SELECTION_COLOR = 0x885B8DEF;
    private static final int SCROLLBAR_TRACK = 0x30FFFFFF;
    private static final int SCROLLBAR_THUMB = 0xFFB0B0B0;
    private static final char COLOR_CHAR = '\u00a7';

    private final Font font;
    // 每行是 {起始下标, 结束下标}
    private final List<int[]> lines = new ArrayList<>();

    private String value = "";
    private int cursor;
    private int anchor;
    private int scroll;
    private boolean draggingScrollbar;
    private boolean dragging;
    private Consumer<String> responder;

    public TextArea(Font font, int x, int y, int width, int height, Component narration) {
        super(x, y, width, height, narration);
        this.font = font;
        reflow();
    }

    public String getValue() {
        return value;
    }

    public void setValue(String text) {
        String next = normalize(text);
        boolean changed = !next.equals(value);
        this.value = next;
        this.cursor = value.length();
        this.anchor = cursor;
        reflow();
        scrollToCursor();
        if (changed) fireChanged();
    }

    public void setResponder(Consumer<String> responder) {
        this.responder = responder;
    }

    // 在光标处插入，有选区时替换选区
    public void insert(String text) {
        String added = normalize(text);
        int start = Math.min(cursor, anchor);
        int end = Math.max(cursor, anchor);
        String next = value.substring(0, start) + added + value.substring(end);
        if (next.equals(value)) return;
        this.value = next;
        this.cursor = start + added.length();
        this.anchor = cursor;
        reflow();
        scrollToCursor();
        fireChanged();
    }

    // 插在选区开头，选中的文字保留
    public void insertAtSelectionStart(String text) {
        cursor = Math.min(cursor, anchor);
        anchor = cursor;
        insert(text);
    }

    @Override
    public AbstractWidget widget() {
        return this;
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (!isFocused() || !active) return false;
        if (c < ' ' || c == 127) return false;
        insert(String.valueOf(c));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!isFocused() || !active) return false;
        boolean shift = Screen.hasShiftDown();

        if (Screen.isSelectAll(keyCode)) {
            anchor = 0;
            cursor = value.length();
            return true;
        }
        if (Screen.isCopy(keyCode)) {
            setClipboard(selectedText());
            return true;
        }
        if (Screen.isCut(keyCode)) {
            setClipboard(selectedText());
            insert("");
            return true;
        }
        if (Screen.isPaste(keyCode)) {
            insert(Minecraft.getInstance().keyboardHandler.getClipboard());
            return true;
        }

        return switch (keyCode) {
            case 257, 335 -> {
                insert("\n");
                yield true;
            }
            case 259 -> {
                delete(-1);
                yield true;
            }
            case 261 -> {
                delete(1);
                yield true;
            }
            case 262 -> {
                moveCursor(1, shift);
                yield true;
            }
            case 263 -> {
                moveCursor(-1, shift);
                yield true;
            }
            case 264 -> {
                moveLine(1, shift);
                yield true;
            }
            case 265 -> {
                moveLine(-1, shift);
                yield true;
            }
            case 268 -> {
                setCursor(lineStart(cursor), shift);
                yield true;
            }
            case 269 -> {
                setCursor(lineEnd(cursor), shift);
                yield true;
            }
            default -> false;
        };
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0 || !active || !visible) return false;

        if (overScrollbar(mouseX, mouseY)) {
            draggingScrollbar = true;
            scrollToMouse(mouseY);
            return true;
        }
        if (!clicked(mouseX, mouseY)) return false;

        // 先定位再把锚点对齐，否则会选中“旧光标到点击处”这一段
        boolean shift = Screen.hasShiftDown();
        seekTo(mouseX, mouseY);
        if (!shift) {
            anchor = cursor;
        }
        dragging = true;
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingScrollbar && button == 0) {
            scrollToMouse(mouseY);
            return true;
        }
        if (!dragging || button != 0) return false;
        seekTo(mouseX, mouseY);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = false;
        draggingScrollbar = false;
        return false;
    }

    // 1.21：mouseScrolled 多了横向分量，竖直滚动用 scrollY
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (maxScroll() <= 0 || !clicked(mouseX, mouseY)) return false;
        scroll = Mth.clamp(scroll - (int) (scrollY * LINE_H * 2), 0, maxScroll());
        return true;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();

        graphics.fill(x, y, x + w, y + h, BACKGROUND_COLOR);
        int border = isFocused() ? BORDER_FOCUSED_COLOR : BORDER_COLOR;
        graphics.fill(x, y, x + w, y + 1, border);
        graphics.fill(x, y + h - 1, x + w, y + h, border);
        graphics.fill(x, y, x + 1, y + h, border);
        graphics.fill(x + w - 1, y, x + w, y + h, border);

        int selStart = Math.min(cursor, anchor);
        int selEnd = Math.max(cursor, anchor);
        int cursorLine = lineOf(cursor);
        boolean blink = (System.currentTimeMillis() / 300) % 2 == 0;

        graphics.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
        for (int i = 0; i < lines.size(); i++) {
            int lineY = y + PADDING + i * LINE_H - scroll;
            if (lineY + LINE_H <= y + 1 || lineY >= y + h - 1) continue;

            int[] line = lines.get(i);
            int lineX = x + PADDING;

            if (selStart != selEnd && selEnd > line[0] && selStart < line[1]) {
                int from = lineX + textWidth(line[0], Math.max(selStart, line[0]));
                int to = lineX + textWidth(line[0], Math.min(selEnd, line[1]));
                graphics.fill(from, lineY - 1, to, lineY + LINE_H - 1, SELECTION_COLOR);
            }

            graphics.drawString(font, FormattedCharSequence.forward(displayText(line[0], line[1]), Style.EMPTY),
                    lineX, lineY, TEXT_COLOR, false);

            if (isFocused() && blink && i == cursorLine) {
                int cursorX = lineX + textWidth(line[0], Mth.clamp(cursor, line[0], line[1]));
                graphics.fill(cursorX, lineY - 1, cursorX + 1, lineY + LINE_H - 1, CURSOR_COLOR);
            }
        }
        graphics.disableScissor();

        renderScrollbar(graphics);
    }

    private void renderScrollbar(GuiGraphics graphics) {
        int max = maxScroll();
        if (max <= 0) return;

        int trackX = scrollbarX();
        int trackTop = scrollbarTop();
        int trackH = scrollbarTrackH();
        graphics.fill(trackX, trackTop, trackX + SCROLLBAR_W, trackTop + trackH, SCROLLBAR_TRACK);

        int thumbH = scrollbarThumbH();
        int thumbY = trackTop + (trackH - thumbH) * scroll / max;
        graphics.fill(trackX, thumbY, trackX + SCROLLBAR_W, thumbY + thumbH, SCROLLBAR_THUMB);
    }

    private int scrollbarX() {
        return getX() + getWidth() - SCROLLBAR_W - 1;
    }

    private int scrollbarTop() {
        return getY() + 2;
    }

    private int scrollbarTrackH() {
        return getHeight() - 4;
    }

    private int scrollbarThumbH() {
        int trackH = scrollbarTrackH();
        int contentH = lines.size() * LINE_H;
        return Math.max(10, trackH * (getHeight() - PADDING * 2) / Math.max(1, contentH));
    }

    private boolean overScrollbar(double mouseX, double mouseY) {
        if (maxScroll() <= 0) return false;
        return mouseX >= scrollbarX() - 2 && mouseX <= scrollbarX() + SCROLLBAR_W + 2
                && mouseY >= scrollbarTop() && mouseY <= scrollbarTop() + scrollbarTrackH();
    }

    private void scrollToMouse(double mouseY) {
        int max = maxScroll();
        if (max <= 0) {
            scroll = 0;
            return;
        }
        int trackH = scrollbarTrackH();
        int thumbH = scrollbarThumbH();
        double ratio = (mouseY - scrollbarTop() - thumbH / 2.0D) / Math.max(1, trackH - thumbH);
        scroll = Mth.clamp((int) Math.round(ratio * max), 0, max);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }

    private void fireChanged() {
        if (responder != null) responder.accept(value);
    }

    // 按字面量宽度分行，换行符与硬换行都算
    private void reflow() {
        lines.clear();
        int maxWidth = Math.max(1, getWidth() - PADDING * 2 - SCROLLBAR_W - 2);
        int start = 0;
        int width = 0;

        for (int i = 0; i < value.length(); ) {
            int cp = value.codePointAt(i);
            int size = Character.charCount(cp);
            if (cp == '\n') {
                lines.add(new int[]{start, i});
                i += size;
                start = i;
                width = 0;
                continue;
            }
            int charWidth = codePointWidth(cp);
            if (width + charWidth > maxWidth && i > start) {
                lines.add(new int[]{start, i});
                start = i;
                width = 0;
            }
            width += charWidth;
            i += size;
        }
        lines.add(new int[]{start, value.length()});
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    // § 在默认字体里是空白字形、宽度为 0，显示成 & 才有字宽
    private int codePointWidth(int codePoint) {
        if (codePoint == COLOR_CHAR) return font.width("&");
        return font.width(new String(Character.toChars(codePoint)));
    }

    private String displayText(int from, int to) {
        return value.substring(from, to).replace(COLOR_CHAR, '&');
    }

    private int textWidth(int from, int to) {
        int width = 0;
        for (int i = from; i < to; ) {
            int cp = value.codePointAt(i);
            width += codePointWidth(cp);
            i += Character.charCount(cp);
        }
        return width;
    }

    private int maxScroll() {
        return Math.max(0, lines.size() * LINE_H - (getHeight() - PADDING * 2));
    }

    private int lineOf(int index) {
        for (int i = 0; i < lines.size(); i++) {
            int[] line = lines.get(i);
            if (index >= line[0] && index <= line[1]) return i;
        }
        return Math.max(0, lines.size() - 1);
    }

    private int lineStart(int index) {
        return lines.get(lineOf(index))[0];
    }

    private int lineEnd(int index) {
        return lines.get(lineOf(index))[1];
    }

    private void seekTo(double mouseX, double mouseY) {
        int lineIndex = Mth.clamp((int) ((mouseY - getY() - PADDING + scroll) / LINE_H), 0, lines.size() - 1);
        int[] line = lines.get(lineIndex);
        int targetX = (int) (mouseX - getX() - PADDING);

        int index = line[0];
        int width = 0;
        for (int i = line[0]; i < line[1]; ) {
            int cp = value.codePointAt(i);
            int charWidth = codePointWidth(cp);
            if (width + charWidth / 2 >= targetX) break;
            width += charWidth;
            i += Character.charCount(cp);
            index = i;
        }
        cursor = index;
    }

    private void moveCursor(int delta, boolean keepAnchor) {
        setCursor(cursor + delta, keepAnchor);
    }

    // 上下移动时保持像素列位置
    private void moveLine(int delta, boolean keepAnchor) {
        int line = lineOf(cursor);
        int target = Mth.clamp(line + delta, 0, lines.size() - 1);
        if (target == line) return;

        int column = textWidth(lines.get(line)[0], cursor);
        int[] targetLine = lines.get(target);
        int index = targetLine[0];
        int width = 0;
        for (int i = targetLine[0]; i < targetLine[1]; ) {
            int cp = value.codePointAt(i);
            int charWidth = codePointWidth(cp);
            if (width + charWidth / 2 >= column) break;
            width += charWidth;
            i += Character.charCount(cp);
            index = i;
        }
        setCursor(index, keepAnchor);
    }

    private void setCursor(int index, boolean keepAnchor) {
        cursor = Mth.clamp(index, 0, value.length());
        if (!keepAnchor) anchor = cursor;
        scrollToCursor();
    }

    private void delete(int delta) {
        if (cursor != anchor) {
            insert("");
            return;
        }
        int target = cursor + delta;
        if (target < 0 || target > value.length()) return;

        int start = Math.min(cursor, target);
        int end = Math.max(cursor, target);
        value = value.substring(0, start) + value.substring(end);
        cursor = start;
        anchor = cursor;
        reflow();
        scrollToCursor();
        fireChanged();
    }

    private void scrollToCursor() {
        int line = lineOf(cursor);
        int top = line * LINE_H;
        int height = getHeight() - PADDING * 2;
        if (top < scroll) {
            scroll = top;
        } else if (top + LINE_H > scroll + height) {
            scroll = top + LINE_H - height;
        }
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    private String selectedText() {
        int start = Math.min(cursor, anchor);
        int end = Math.max(cursor, anchor);
        return start == end ? "" : value.substring(start, end);
    }

    private static void setClipboard(String text) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text);
    }

    private static String normalize(String text) {
        return text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n');
    }
}
