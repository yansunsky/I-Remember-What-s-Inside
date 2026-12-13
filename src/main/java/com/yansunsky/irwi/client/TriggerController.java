package com.yansunsky.irwi.client;

import com.yansunsky.irwi.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.yansunsky.irwi.client.memory.ContainerMemory;
import com.yansunsky.irwi.client.memory.MemoryStore;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 决定当前这一帧应该显示哪些容器的面板。
 *
 * <p>三种模式的候选集来源不同，但最终都要经过同一套校验：
 * 有非空记忆、方块类型匹配、面板面未被遮挡、视线可达。
 */
public final class TriggerController {
    private static final TriggerController INSTANCE = new TriggerController();

    private PreviewMode mode = PreviewMode.NEARBY;

    /** 模式 3 的准星停留计时。 */
    @Nullable
    private BlockPos lastTarget = null;
    private long targetSinceMillis = 0L;

    private TriggerController() {
    }

    public static TriggerController get() {
        return INSTANCE;
    }

    public PreviewMode mode() {
        return this.mode;
    }

    /** 循环切换到下一个模式。 */
    public PreviewMode cycleMode() {
        this.mode = this.mode.next();
        resetTargetTimer();
        return this.mode;
    }

    public void resetTargetTimer() {
        this.lastTarget = null;
        this.targetSinceMillis = 0L;
    }

    /** 计算当前应显示的面板列表。 */
    public List<PreviewTarget> collect() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        Player player = mc.player;
        if (level == null || player == null || mc.options.hideGui) {
            return List.of();
        }
        // 打开任意界面时不绘制世界空间面板，避免和 GUI 重叠
        if (mc.screen != null) {
            return List.of();
        }

        return switch (this.mode) {
            case NEARBY -> collectInRange(level, player, ClientConfig.NEARBY_RADIUS.get());
            case ALWAYS -> collectInRange(level, player, ClientConfig.ALWAYS_MAX_DISTANCE.get());
            case TARGETED -> collectTargeted(level, player);
        };
    }

    // ------------------------------------------------------------ 三种模式

    private List<PreviewTarget> collectInRange(ClientLevel level, Player player, int distance) {
        double rangeSq = (double) distance * distance;
        Vec3 eye = player.getEyePosition();
        List<PreviewTarget> out = new ArrayList<>();
        var memories = MemoryStore.get().currentMemories();
        for (var entry : memories.entrySet()) {
            BlockPos nearest = entry.getKey();
            ContainerMemory memory = entry.getValue();
            BlockPos other = memory.partnerPos();
            // 伙伴坐标后来单独保存了记忆时，由该坐标自己的记录负责显示。
            if (other != null && memories.containsKey(other)) {
                other = null;
            }
            if (other != null && other.distToCenterSqr(eye) < nearest.distToCenterSqr(eye)) {
                BlockPos primary = nearest;
                nearest = other;
                other = primary;
            }
            PreviewTarget target = nearest.distToCenterSqr(eye) <= rangeSq
                    ? validate(level, player, nearest, memory) : null;
            if (target == null && other != null && other.distToCenterSqr(eye) <= rangeSq) {
                target = validate(level, player, other, memory);
            }
            if (target != null) {
                out.add(target);
            }
        }
        return out;
    }

    private List<PreviewTarget> collectTargeted(ClientLevel level, Player player) {
        Minecraft mc = Minecraft.getInstance();
        HitResult hit = mc.hitResult;
        if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
            resetTargetTimer();
            return List.of();
        }
        BlockPos pos = blockHit.getBlockPos();
        ContainerMemory memory = MemoryStore.get().find(pos);
        if (memory == null || !memory.matchesBlock(level.getBlockState(pos).getBlock())) {
            resetTargetTimer();
            return List.of();
        }

        long now = System.currentTimeMillis();
        if (!pos.equals(this.lastTarget)) {
            this.lastTarget = pos;
            this.targetSinceMillis = now;
        }
        if (now - this.targetSinceMillis < ClientConfig.TARGETED_DELAY_MS.get()) {
            return List.of();
        }

        PreviewTarget target = validate(level, player, pos, memory);
        return target == null ? List.of() : List.of(target);
    }

    // ------------------------------------------------------------ 统一校验

    /**
     * 对单个坐标做完整校验，通过则返回可渲染的目标，否则返回 null。
     */
    @Nullable
    private PreviewTarget validate(ClientLevel level, Player player, BlockPos pos, ContainerMemory memory) {
        if (!level.isLoaded(pos) || !memory.matchesBlock(level.getBlockState(pos).getBlock())) {
            return null;
        }
        var disabledCategories = ClientConfig.DISABLED_CATEGORIES.get();
        if (!disabledCategories.isEmpty() && disabledCategories.contains(memory.categoryId().toString())) {
            return null;
        }
        if (memory.items().stream().allMatch(ItemStack::isEmpty)) {
            return null;
        }
        Direction face = pickFace(level, player, pos);
        if (face == null) {
            return null;
        }
        // 视线与遮挡
        if (!hasLineOfSight(level, player, pos, face)) {
            return null;
        }
        return new PreviewTarget(pos, face, memory);
    }

    /**
     * 选择面板贴附的那一面。
     *
     * <p>规则：在所有"外侧没有被实心方块挡住"的面里，取法线与"方块→玩家"方向
     * 夹角最小（点积最大）的那个。也就是玩家几何上最容易看到的那一面。
     * 若该面背对玩家（点积 <= 0），说明没有任何面朝向玩家，直接不显示。
     */
    @Nullable
    private Direction pickFace(ClientLevel level, Player player, BlockPos pos) {
        Vec3 eye = player.getEyePosition();
        Vec3 blockCenter = Vec3.atCenterOf(pos);
        Vec3 toPlayer = eye.subtract(blockCenter).normalize();

        Direction best = null;
        double bestDot = -Double.MAX_VALUE;
        for (Direction candidate : Direction.values()) {
            if (!isFaceOpen(level, pos, candidate)) {
                continue;
            }
            Vec3 normal = Vec3.atLowerCornerOf(candidate.getNormal());
            double dot = normal.dot(toPlayer);
            if (dot > bestDot) {
                bestDot = dot;
                best = candidate;
            }
        }
        // 必须真的朝向玩家
        return best != null && bestDot > 0.0 ? best : null;
    }

    /** 该面外侧是否没有实心方块遮挡。 */
    private boolean isFaceOpen(ClientLevel level, BlockPos pos, Direction face) {
        BlockPos neighbor = pos.relative(face);
        if (!level.isLoaded(neighbor)) {
            return false;
        }
        BlockState neighborState = level.getBlockState(neighbor);
        // 非实心、或不是完整碰撞体，就认为不遮挡
        return !neighborState.isSolidRender(level, neighbor);
    }

    /**
     * 从眼睛到面板锚点的视线是否通畅。
     *
     * <p>终点直接取锚点（面外侧 0.502 处），此时射线不会命中目标方块自身，
     * 所以任何非 MISS 的命中都是真的遮挡物。
     */
    private boolean hasLineOfSight(ClientLevel level, Player player, BlockPos pos, Direction face) {
        Vec3 eye = player.getEyePosition();
        Vec3 anchor = Vec3.atCenterOf(pos).add(
                face.getStepX() * 0.502,
                face.getStepY() * 0.502,
                face.getStepZ() * 0.502);

        if (eye.distanceToSqr(anchor) < 1.0E-4) {
            return true;
        }
        BlockHitResult hit = level.clip(new net.minecraft.world.level.ClipContext(
                eye,
                anchor,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                player));
        // 命中目标方块本身说明射线擦到了它的边角，也算通
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    /** 一个可渲染的面板目标。 */
    public record PreviewTarget(BlockPos pos, Direction face, ContainerMemory memory) {
        /** 面板锚点：方块表面中心，沿法线略微外推以避免 z-fighting。 */
        public Vec3 anchor() {
            return Vec3.atCenterOf(this.pos).add(
                    this.face.getStepX() * 0.502,
                    this.face.getStepY() * 0.502,
                    this.face.getStepZ() * 0.502);
        }
    }
}
