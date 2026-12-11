package com.yansunsky.irwi.client;

import com.yansunsky.irwi.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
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
 * 有记忆、方块类型匹配、面板面未被遮挡、视线可达。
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

    /** 是否支持该方块作为容器。第一阶段只支持箱子和木桶。 */
    public static boolean isSupported(Block block) {
        return block == Blocks.CHEST || block == Blocks.TRAPPED_CHEST || block == Blocks.BARREL;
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
            case NEARBY -> collectNearby(level, player);
            case ALWAYS -> collectAlways(level, player);
            case TARGETED -> collectTargeted(level, player);
        };
    }

    // ------------------------------------------------------------ 三种模式

    private List<PreviewTarget> collectNearby(ClientLevel level, Player player) {
        int radius = ClientConfig.NEARBY_RADIUS.get();
        double radiusSq = (double) radius * radius;
        Vec3 eye = player.getEyePosition();
        List<PreviewTarget> out = new ArrayList<>();

        BlockPos center = player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-radius, -radius, -radius),
                center.offset(radius, radius, radius))) {
            // betweenClosed 复用同一个可变 BlockPos，必须 immutable 化再使用
            BlockPos p = pos.immutable();
            Vec3 blockCenter = Vec3.atCenterOf(p);
            if (blockCenter.distanceToSqr(eye) > radiusSq) {
                continue;
            }
            PreviewTarget target = validate(level, player, p);
            if (target != null) {
                out.add(target);
            }
        }
        return out;
    }

    private List<PreviewTarget> collectAlways(ClientLevel level, Player player) {
        int maxDistance = ClientConfig.ALWAYS_MAX_DISTANCE.get();
        double maxSq = (double) maxDistance * maxDistance;
        Vec3 eye = player.getEyePosition();
        List<PreviewTarget> out = new ArrayList<>();

        // 只扫已加载区块里的方块实体，避免遍历整个世界
        int chunkRadius = Math.min(maxDistance >> 4, 8) + 1;
        ChunkPos centerChunk = new ChunkPos(player.blockPosition());
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                int cx = centerChunk.x + dx;
                int cz = centerChunk.z + dz;
                if (!level.hasChunk(cx, cz)) {
                    continue;
                }
                LevelChunk chunk = level.getChunk(cx, cz);
                for (var entry : chunk.getBlockEntities().entrySet()) {
                    BlockPos p = entry.getKey();
                    if (Vec3.atCenterOf(p).distanceToSqr(eye) > maxSq) {
                        continue;
                    }
                    PreviewTarget target = validate(level, player, p);
                    if (target != null) {
                        out.add(target);
                    }
                }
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
        BlockState state = level.getBlockState(pos);
        if (!isSupported(state.getBlock())) {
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

        PreviewTarget target = validate(level, player, pos);
        return target == null ? List.of() : List.of(target);
    }

    // ------------------------------------------------------------ 统一校验

    /**
     * 对单个坐标做完整校验，通过则返回可渲染的目标，否则返回 null。
     */
    @Nullable
    private PreviewTarget validate(ClientLevel level, Player player, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return null;
        }
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();
        if (!isSupported(block)) {
            return null;
        }
        // 必须有记忆
        MemoryStore.MemoryHit hit = MemoryStore.get().findHit(pos);
        if (hit == null) {
            return null;
        }
        ContainerMemory memory = hit.memory();
        // 方块类型必须仍然匹配（拆毁或换成别的容器 → 不显示）
        if (!memory.matchesBlock(block)) {
            return null;
        }
        // 大箱子合并显示：只在记忆真正挂靠的那一半画。
        // 直接用主键判定而不是比较 partnerPos —— 从副键反查时 partnerPos 恰好等于查询坐标，
        // 那句比较会恒成立，导致两半各画一块。
        if (memory.partnerPos() != null && !pos.equals(hit.primary())) {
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
