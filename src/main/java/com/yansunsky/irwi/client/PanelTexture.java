package com.yansunsky.irwi.client;

/**
 * 面板的几何与贴图布局常量，取自原版 {@code textures/gui/container/generic_54.png}。
 *
 * <p>原版箱子界面布局（已对照 ContainerScreen 源码核实）：
 * <ul>
 *   <li>贴图整体 256×256</li>
 *   <li>上盖区域：176 × (行数×18 + 17)，从 (0,0) 起</li>
 *   <li>格子从 (8,18) 开始，间距 18</li>
 * </ul>
 */
public final class PanelTexture {
    /** 面板宽度，等于原版 GUI 宽度。 */
    public static final int WIDTH = 176;

    /** 每行的格数。 */
    public static final int SLOTS_PER_ROW = 9;

    /** 格子边长与间距。 */
    public static final int SLOT_SIZE = 18;

    /** 首行格子的贴图坐标。 */
    public static final int SLOT_ORIGIN_X = 8;
    public static final int SLOT_ORIGIN_Y = 18;

    /** 顶部标题区域高度。 */
    public static final int HEADER_HEIGHT = 17;

    /** 底部时间栏高度（自绘区域）。 */
    public static final int TIME_BAR_HEIGHT = 13;

    private PanelTexture() {
    }

    public static int slotX(int slot) {
        return SLOT_ORIGIN_X + slot % SLOTS_PER_ROW * SLOT_SIZE;
    }

    public static int slotY(int slot) {
        return SLOT_ORIGIN_Y + slot / SLOTS_PER_ROW * SLOT_SIZE;
    }

    /** 给定行数时，物品区域的高度。 */
    public static int itemAreaHeight(int rows) {
        return rows * SLOT_SIZE;
    }

    /** 给定行数时，面板整体高度 = 上盖 + 格子区 + 时间栏。 */
    public static int panelHeight(int rows) {
        return HEADER_HEIGHT + itemAreaHeight(rows) + TIME_BAR_HEIGHT;
    }

    /** 行数由格数推出。 */
    public static int rowsOf(int slots) {
        return slots <= 0 ? 3 : (slots + SLOTS_PER_ROW - 1) / SLOTS_PER_ROW;
    }
}
