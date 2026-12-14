package com.yansunsky.irwi.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yansunsky.irwi.client.TriggerController.PreviewTarget;
import com.yansunsky.irwi.client.memory.ContainerMemory;
import com.yansunsky.irwi.config.ClientConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.SequencedMap;

/** 在世界空间绘制朝向相机的容器记忆面板。 */
public final class PreviewRenderer {
    private static final float VANILLA_TEXTURE_SIZE = 256.0F;

    /** 面板宽度占方块的比例。略小于 1，避免压到相邻方块。 */
    private static final float PANEL_FILL = 0.95F;

    /** GUI 坐标的 Z 轴朝向相机。前景和底板之间留出深度间隔。 */
    private static final float FOREGROUND_Z = 1.0F;
    private static final float COUNT_Z = FOREGROUND_Z + 1.0F;
    private static final float ITEM_DEPTH_SCALE = 0.02F;

    /** 相对时间文本的刷新间隔：每分钟重算一次即可。 */
    private static final long TEXT_REFRESH_MS = 60_000L;

    private static final PreviewRenderer INSTANCE = new PreviewRenderer();

    private final MultiBufferSource.BufferSource buffers = createPanelBuffers();
    private long lastTextRefresh = 0L;
    private long cachedTextNow = 0L;

    private PreviewRenderer() {
    }

    private static MultiBufferSource.BufferSource createPanelBuffers() {
        // 独立缓冲避免提交世界几何。附魔光效需要和物品模型同时写入不同的缓冲。
        SequencedMap<RenderType, ByteBufferBuilder> glintBuffers = new LinkedHashMap<>();
        for (RenderType type : List.of(RenderType.glint(), RenderType.entityGlintDirect(),
                RenderType.entityGlint(), RenderType.glintTranslucent(), RenderType.armorEntityGlint())) {
            glintBuffers.put(type, new ByteBufferBuilder(RenderType.TRANSIENT_BUFFER_SIZE));
        }
        return MultiBufferSource.immediateWithBuffers(glintBuffers,
                new ByteBufferBuilder(RenderType.TRANSIENT_BUFFER_SIZE));
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui || mc.screen != null) {
            return;
        }
        List<PreviewTarget> targets = TriggerController.get().collect();
        if (targets.isEmpty()) {
            return;
        }
        INSTANCE.renderAll(event, mc, targets);
    }

    private void renderAll(RenderLevelStageEvent event, Minecraft mc, List<PreviewTarget> targets) {
        // 相对时间每分钟刷新一次，不必每帧都算
        long now = System.currentTimeMillis();
        if (now - this.lastTextRefresh > TEXT_REFRESH_MS) {
            this.lastTextRefresh = now;
            this.cachedTextNow = now;
        }

        PoseStack poseStack = new PoseStack();
        Camera camera = event.getCamera();
        Vec3 cameraPos = camera.getPosition();
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        float panelWidth = PANEL_FILL * (ClientConfig.PANEL_SCALE.get() / 100.0F);
        double gap = ClientConfig.PANEL_GAP.get() / 16.0;

        for (PreviewTarget target : targets) {
            ContainerMemory memory = target.memory();
            PanelTexture layout = memory.layout();
            int width = layout.width();
            int panelHeight = layout.panelHeight();
            float pixel = panelWidth / width;

            Direction face = target.face();
            Direction.Axis axis = face.getAxis();
            // 沿表面法线外推半个投影宽度，避免面板边缘切进箱体。
            double horizontalSpan = Math.abs(axis.choose(left.x, left.y, left.z)) * width;
            double verticalSpan = Math.abs(axis.choose(up.x, up.y, up.z)) * panelHeight;
            Vec3 anchor = target.anchor().relative(face, gap + (horizontalSpan + verticalSpan) * pixel * 0.5);

            poseStack.pushPose();
            poseStack.translate(anchor.x - cameraPos.x, anchor.y - cameraPos.y, anchor.z - cameraPos.z);
            poseStack.mulPose(camera.rotation());
            poseStack.scale(pixel, -pixel, pixel);
            poseStack.translate(-width * 0.5F, -panelHeight * 0.5F, 0.0F);

            renderBackground(poseStack, buffers, layout);
            buffers.endBatch();
            renderItems(poseStack, buffers, mc, memory);
            renderItemCounts(poseStack, buffers, mc.font, memory);
            renderTimeBar(poseStack, buffers, mc.font, memory);
            buffers.endBatch();
            poseStack.popPose();
        }
    }

    /** 绘制原版容器区或通用槽位，以及底部时间栏。 */
    private void renderBackground(PoseStack poseStack, MultiBufferSource buffers, PanelTexture layout) {
        int width = layout.width();
        int itemBottom = layout.contentHeight();
        Matrix4f matrix = poseStack.last().pose();
        ResourceLocation background = layout.background();
        if (background != null) {
            VertexConsumer textured = buffers.getBuffer(RenderType.text(background));
            texturedQuad(textured, matrix, 0, 0, width, itemBottom, 0.0F, 0.0F,
                    width / VANILLA_TEXTURE_SIZE, itemBottom / VANILLA_TEXTURE_SIZE);
        } else {
            fillRect(buffers.getBuffer(RenderType.debugQuads()), matrix, 0, 0, width, itemBottom, 0xFFC6C6C6);
            // 槽框稍稍离开底板，避免共面闪烁。
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0F, 0.125F);
            Matrix4f slotMatrix = poseStack.last().pose();
            VertexConsumer textured = buffers.getBuffer(RenderType.text(PanelTexture.SLOT_BACKGROUND));
            for (int i = 0; i < layout.slots().size(); i++) {
                int x = layout.slotX(i) - 1;
                int y = layout.slotY(i) - 1;
                texturedQuad(textured, slotMatrix, x, y, x + PanelTexture.SLOT_SPACING,
                        y + PanelTexture.SLOT_SPACING, 0.0F, 0.0F, 1.0F, 1.0F);
            }
            poseStack.popPose();
        }

        VertexConsumer solid = buffers.getBuffer(RenderType.debugQuads());
        fillRect(solid, matrix, 0, itemBottom, width, itemBottom + 1, 0xFF373737);
        fillRect(solid, matrix, 0, itemBottom + 1, width, layout.panelHeight(), 0xFF1E1E1E);
    }

    /** 逐格画物品图标。 */
    private void renderItems(PoseStack poseStack, MultiBufferSource.BufferSource buffers, Minecraft mc,
                             ContainerMemory memory) {
        ItemRenderer itemRenderer = mc.getItemRenderer();
        Boolean blockLight = null;
        PanelTexture layout = memory.layout();
        try {
            for (int i = 0; i < memory.size(); i++) {
                ItemStack stack = memory.items().get(i);
                if (stack.isEmpty()) {
                    continue;
                }
                BakedModel model = itemRenderer.getModel(stack, mc.level, null, 0);
                boolean usesBlockLight = model.usesBlockLight();
                if (blockLight == null || blockLight != usesBlockLight) {
                    buffers.endBatch();
                    if (usesBlockLight) {
                        Lighting.setupFor3DItems();
                    } else {
                        Lighting.setupForFlatItems();
                    }
                    blockLight = usesBlockLight;
                }

                poseStack.pushPose();
                poseStack.translate(layout.slotX(i) + 8, layout.slotY(i) + 8, FOREGROUND_Z);
                // 原版 GUI 光照使用 GUI 空间的法线。位置矩阵继续随面板变换。
                poseStack.last().normal().identity();
                poseStack.scale(16.0F, -16.0F, 16.0F);
                // 只压缩顶点的深度，让模型留在底板前方并保留正常的光照法线。
                poseStack.last().pose().scale(1.0F, 1.0F, ITEM_DEPTH_SCALE);
                itemRenderer.render(stack, ItemDisplayContext.GUI, false, poseStack, buffers,
                        LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, model);
                poseStack.popPose();
            }
            buffers.endBatch();
        } finally {
            if (blockLight != null) {
                if (mc.level.effects().constantAmbientLight()) {
                    Lighting.setupNetherLevel();
                } else {
                    Lighting.setupLevel();
                }
            }
        }
    }

    private void renderItemCounts(PoseStack poseStack, MultiBufferSource buffers, Font font, ContainerMemory memory) {
        poseStack.pushPose();
        poseStack.translate(0.0F, 0.0F, COUNT_Z);
        Matrix4f matrix = poseStack.last().pose();
        PanelTexture layout = memory.layout();
        for (int i = 0; i < memory.size(); i++) {
            ItemStack stack = memory.items().get(i);
            if (stack.isEmpty() || stack.getCount() == 1) {
                continue;
            }
            String count = Integer.toString(stack.getCount());
            int x = layout.slotX(i) + 17 - font.width(count);
            int y = layout.slotY(i) + 9;
            font.drawInBatch(count, x, y, 0xFFFFFFFF, true, matrix, buffers,
                    Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        }
        poseStack.popPose();
    }

    /** 底部时间栏文字。 */
    private void renderTimeBar(PoseStack poseStack, MultiBufferSource buffers, Font font,
                               ContainerMemory memory) {
        PanelTexture layout = memory.layout();
        String text = TimeFormatter.describe(memory.closedAtMillis(), this.cachedTextNow).getString();
        float x = (layout.width() - font.width(text)) * 0.5F;
        float y = layout.contentHeight() + 3.0F;

        poseStack.translate(0.0F, 0.0F, FOREGROUND_Z);
        font.drawInBatch(text, x, y, 0xFFE0E0E0, false, poseStack.last().pose(), buffers,
                Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
    }

    // -------------------------------------------------------------- 绘制工具

    /**
     * 带贴图的矩形（GUI 像素坐标：{@code y0} 在上、{@code y1} 在下）。
     *
     * <p>顶点按左上 → 左下 → 右下 → 右上给出，UV 与 GUI 贴图习惯一致。
     */
    private static void texturedQuad(VertexConsumer consumer, Matrix4f matrix,
                                     float x0, float y0, float x1, float y1,
                                     float u0, float v0, float u1, float v1) {
        texturedVertex(consumer, matrix, x0, y0, u0, v0);
        texturedVertex(consumer, matrix, x0, y1, u0, v1);
        texturedVertex(consumer, matrix, x1, y1, u1, v1);
        texturedVertex(consumer, matrix, x1, y0, u1, v0);
    }

    private static void texturedVertex(VertexConsumer consumer, Matrix4f matrix,
                                       float x, float y, float u, float v) {
        consumer.addVertex(matrix, x, y, 0.0F)
                .setColor(0xFFFFFFFF)
                .setUv(u, v)
                .setLight(LightTexture.FULL_BRIGHT);
    }

    /** 纯色矩形。 */
    private static void fillRect(VertexConsumer consumer, Matrix4f matrix,
                                 float x0, float y0, float x1, float y1, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        consumer.addVertex(matrix, x0, y0, 0.0F).setColor(r, g, b, a);
        consumer.addVertex(matrix, x0, y1, 0.0F).setColor(r, g, b, a);
        consumer.addVertex(matrix, x1, y1, 0.0F).setColor(r, g, b, a);
        consumer.addVertex(matrix, x1, y0, 0.0F).setColor(r, g, b, a);
    }
}
