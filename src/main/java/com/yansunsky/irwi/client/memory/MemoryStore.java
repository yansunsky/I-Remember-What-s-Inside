package com.yansunsky.irwi.client.memory;

import com.mojang.logging.LogUtils;
import com.yansunsky.irwi.client.IRememberClient;
import com.yansunsky.irwi.client.PanelTexture;
import com.yansunsky.irwi.client.PanelTexture.SlotPosition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 容器记忆的读写与持久化。
 *
 * <p>按 世界 + 维度 分区存储，每个分区一个 NBT 文件，而不是每个坐标一个文件——
 * 后者会在长期游玩中产生成千上万个小文件。
 */
public final class MemoryStore {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 单个分区文件的保留上限，超出后按关闭时间淘汰最老的条目。 */
    private static final int MAX_ENTRIES_PER_DIMENSION = 4096;

    private static final MemoryStore INSTANCE = new MemoryStore();

    /** 当前已加载的分区，key = worldId + '/' + dimension。 */
    private final Map<String, Map<BlockPos, ContainerMemory>> sections = new HashMap<>();

    /**
     * 大箱子另一半的反查索引：伙伴坐标 → 主键坐标。
     *
     * <p>没有它时，处在模式 2 下扫到大箱子的另一半要遍历整个分区，
     * 容器一多就会变成 O(n²)。索引在加载与写入时同步维护。
     */
    private final Map<BlockPos, BlockPos> partnerIndex = new HashMap<>();

    private String loadedSectionKey = "";
    private boolean dirty = false;

    private MemoryStore() {
    }

    public static MemoryStore get() {
        return INSTANCE;
    }

    /** 当前世界与维度的分区键；不在世界中时返回 null。 */
    @Nullable
    private String currentSectionKey() {
        String worldId = IRememberClient.currentWorldId();
        ClientLevel level = Minecraft.getInstance().level;
        if (worldId == null || level == null) {
            return null;
        }
        return worldId + '/' + level.dimension().location();
    }

    /**
     * 当前分区的数据；不在世界中返回 null。
     *
     * <p>返回的 Map 始终可变，调用方可以安全读写。
     */
    @Nullable
    private Map<BlockPos, ContainerMemory> section() {
        String key = currentSectionKey();
        if (key == null) {
            return null;
        }
        if (!key.equals(this.loadedSectionKey)) {
            flush();
            this.sections.clear();
            this.partnerIndex.clear();
            this.loadedSectionKey = key;
            Map<BlockPos, ContainerMemory> loaded = loadSection(key);
            this.sections.put(key, loaded);
            rebuildPartnerIndex(loaded);
        }
        return this.sections.get(key);
    }

    /**
     * 查询某个坐标的记忆，兼容大箱子的另一半：先查坐标本身，再查所有记录里有没有
     * 伙伴坐标指向它的条目。
     */
    @Nullable
    public ContainerMemory find(BlockPos pos) {
        MemoryHit hit = findHit(pos);
        return hit == null ? null : hit.memory();
    }

    /**
     * 同 {@link #find}，但额外返回这份记忆真正挂在哪个坐标上（主键）。
     *
     * <p>大箱子两半指向同一份记忆，渲染时必须知道主键才能判断"该在哪一半画"，
     * 否则从副键反查时读到的 {@code partnerPos} 就是查询坐标本身，比较会退化。
     */
    @Nullable
    public MemoryHit findHit(BlockPos pos) {
        Map<BlockPos, ContainerMemory> sec = section();
        if (sec == null) {
            return null;
        }
        ContainerMemory direct = sec.get(pos);
        if (direct != null) {
            return new MemoryHit(direct, pos);
        }
        BlockPos primary = this.partnerIndex.get(pos);
        if (primary == null) {
            return null;
        }
        ContainerMemory memory = sec.get(primary);
        return memory == null ? null : new MemoryHit(memory, primary);
    }

    /** 命中的记忆及其主键坐标。 */
    public record MemoryHit(ContainerMemory memory, BlockPos primary) {
    }

    /** 当前分区的只读记忆视图，供距离模式查找候选。 */
    public Map<BlockPos, ContainerMemory> currentMemories() {
        Map<BlockPos, ContainerMemory> sec = section();
        return sec == null ? Map.of() : Collections.unmodifiableMap(sec);
    }

    /** 把一条记忆写入内存并标记为待落盘。 */
    public void put(BlockPos pos, ContainerMemory memory) {
        Map<BlockPos, ContainerMemory> sec = section();
        if (sec == null) {
            // 不在世界中，静默放弃
            return;
        }
        // 大箱子换了主键时清掉旧记录，避免同一份记忆挂在两个坐标上。
        // 必须先收集再删除，不能在遍历中直接改 map。
        BlockPos partner = memory.partnerPos();
        if (partner != null) {
            List<BlockPos> stale = new ArrayList<>();
            for (BlockPos existing : sec.keySet()) {
                if (!existing.equals(pos) && existing.equals(partner)) {
                    stale.add(existing);
                }
            }
            stale.forEach(sec::remove);
        }
        sec.put(pos, memory);
        // 覆盖同一坐标时，它旧的伙伴映射必须先作废，否则会留下指向旧 partner 的悬空项
        this.partnerIndex.entrySet().removeIf(entry -> entry.getValue().equals(pos));
        if (partner != null) {
            this.partnerIndex.put(partner, pos);
        }
        // 主键已被淘汰的映射一并清掉
        this.partnerIndex.values().removeIf(primary -> !sec.containsKey(primary));
        this.dirty = true;
        enforceCap(sec);
    }

    /** 依据分区内容重建伙伴反查索引。 */
    private void rebuildPartnerIndex(Map<BlockPos, ContainerMemory> sec) {
        this.partnerIndex.clear();
        for (var e : sec.entrySet()) {
            BlockPos partner = e.getValue().partnerPos();
            if (partner != null) {
                this.partnerIndex.put(partner, e.getKey());
            }
        }
    }

    private void enforceCap(Map<BlockPos, ContainerMemory> sec) {
        if (sec.size() <= MAX_ENTRIES_PER_DIMENSION) {
            return;
        }
        // 按关闭时间从老到新排序，删掉超出的那部分
        var sorted = sec.entrySet().stream()
                .sorted(Map.Entry.comparingByValue((a, b) -> Long.compare(a.closedAtMillis(), b.closedAtMillis())))
                .toList();
        int remove = sec.size() - MAX_ENTRIES_PER_DIMENSION;
        for (int i = 0; i < remove && i < sorted.size(); i++) {
            sec.remove(sorted.get(i).getKey());
        }
        // 被淘汰的条目如果登记过伙伴坐标，索引也要跟着失效
        this.partnerIndex.values().removeIf(primary -> !sec.containsKey(primary));
        this.dirty = true;
    }

    /** 把当前分区写回磁盘（如果有改动）。 */
    public void flush() {
        if (!this.dirty || this.loadedSectionKey.isEmpty()) {
            return;
        }
        Map<BlockPos, ContainerMemory> sec = this.sections.get(this.loadedSectionKey);
        if (sec == null) {
            return;
        }
        try {
            writeSection(this.loadedSectionKey, sec);
            this.dirty = false;
        } catch (IOException e) {
            LOGGER.error("[irwi] 写入记忆文件失败: {}", this.loadedSectionKey, e);
        }
    }

    /** 离开世界时调用：落盘并清空缓存。 */
    public void onWorldUnload() {
        flush();
        this.sections.clear();
        this.partnerIndex.clear();
        this.loadedSectionKey = "";
        this.dirty = false;
    }

    // ---------------------------------------------------------------- 序列化

    private static Path sectionFile(String sectionKey) {
        // sectionKey 形如 "worldId/minecraft:overworld"，拆开成两级目录
        int slash = sectionKey.indexOf('/');
        String worldId = IRememberClient.sanitizeForPath(sectionKey.substring(0, slash));
        String dimension = IRememberClient.sanitizeForPath(sectionKey.substring(slash + 1));
        return IRememberClient.memoryDirectory().resolve(worldId).resolve(dimension + ".nbt");
    }

    private Map<BlockPos, ContainerMemory> loadSection(String sectionKey) {
        Map<BlockPos, ContainerMemory> out = new LinkedHashMap<>();
        Path file = sectionFile(sectionKey);
        if (!Files.exists(file)) {
            return out;
        }
        CompoundTag root;
        boolean removedPot = false;
        try {
            root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
            if (root == null) {
                return out;
            }
            HolderLookup.Provider registries = registryProvider();
            ListTag entries = root.getList("Entries", Tag.TAG_COMPOUND);
            for (var iterator = entries.iterator(); iterator.hasNext();) {
                CompoundTag entry = (CompoundTag) iterator.next();
                Block block = readBlock(entry);
                if (block == Blocks.DECORATED_POT) {
                    iterator.remove();
                    removedPot = true;
                    continue;
                }
                int size = entry.getInt("Size");
                if (block == null || !ContainerMemory.supportsBlock(block) || size < 0) {
                    continue;
                }
                BlockPos pos = BlockPos.of(entry.getLong("Pos"));
                BlockPos partner = entry.contains("Partner") ? BlockPos.of(entry.getLong("Partner")) : null;
                long closedAt = entry.getLong("ClosedAt");
                NonNullList<ItemStack> items = NonNullList.withSize(size, ItemStack.EMPTY);
                if (registries != null) {
                    ListTag itemList = entry.getList("Items", Tag.TAG_COMPOUND);
                    for (int k = 0; k < itemList.size() && k < items.size(); k++) {
                        CompoundTag itemTag = itemList.getCompound(k);
                        int slot = itemTag.getInt("Slot");
                        if (slot >= 0 && slot < items.size()) {
                            ItemStack.parse(registries, itemTag).ifPresent(stack -> {
                                int oversizedCount = itemTag.getInt("OversizedCount");
                                if (oversizedCount > 99) {
                                    stack.setCount(oversizedCount);
                                }
                                items.set(slot, stack);
                            });
                        }
                    }
                }
                PanelTexture layout = readLayout(entry, block, size);
                out.put(pos, new ContainerMemory(items, closedAt, block, partner, layout));
            }
        } catch (Exception e) {
            LOGGER.error("[irwi] 读取记忆文件失败: {}", file, e);
            return out;
        }
        if (removedPot) {
            try {
                writePotCleanup(file, root);
            } catch (IOException e) {
                LOGGER.error("[irwi] 清理旧陶罐记忆失败: {}", file, e);
            }
        }
        return out;
    }

    /** 保留原始 NBT 的其他条目和字段，写入成功后再替换分区文件。 */
    private static void writePotCleanup(Path file, CompoundTag root) throws IOException {
        Path temporary = Files.createTempFile(file.getParent(), "irwi-", ".nbt.tmp");
        try {
            NbtIo.writeCompressed(root, temporary);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    @Nullable
    private static Block readBlock(CompoundTag entry) {
        if (entry.contains("Block", Tag.TAG_INT)) {
            // 0.0.2 的方块类型采用数字 ID。
            return BuiltInRegistries.BLOCK.byId(entry.getInt("Block"));
        }
        ResourceLocation id = ResourceLocation.tryParse(entry.getString("Block"));
        return id == null ? null : BuiltInRegistries.BLOCK.get(id);
    }

    /** 旧版没有槽位坐标，按方块类型和格数重建布局。 */
    private static PanelTexture readLayout(CompoundTag entry, Block block, int size) {
        int[] coordinates = entry.getIntArray("SlotPositions");
        if (!entry.contains("SlotPositions", Tag.TAG_INT_ARRAY) || coordinates.length != 2L * size) {
            return PanelTexture.legacy(block, size);
        }
        ResourceLocation menuId = entry.contains("Menu", Tag.TAG_STRING)
                ? ResourceLocation.tryParse(entry.getString("Menu")) : null;
        List<SlotPosition> slots = new ArrayList<>(size);
        for (int i = 0; i < coordinates.length; i += 2) {
            slots.add(new SlotPosition(coordinates[i], coordinates[i + 1]));
        }
        return PanelTexture.fromMenu(menuId, slots);
    }

    private void writeSection(String sectionKey, Map<BlockPos, ContainerMemory> sec) throws IOException {
        HolderLookup.Provider registries = registryProvider();
        CompoundTag root = new CompoundTag();
        ListTag entries = new ListTag();
        for (var e : sec.entrySet()) {
            ContainerMemory memory = e.getValue();
            BlockPos pos = e.getKey();
            CompoundTag entry = new CompoundTag();
            entry.putLong("Pos", pos.asLong());
            entry.putString("Block", BuiltInRegistries.BLOCK.getKey(memory.blockType()).toString());
            entry.putLong("ClosedAt", memory.closedAtMillis());
            entry.putInt("Size", memory.size());
            PanelTexture layout = memory.layout();
            if (layout.menuId() != null) {
                entry.putString("Menu", layout.menuId().toString());
            }
            int[] coordinates = new int[memory.size() * 2];
            for (int i = 0; i < memory.size(); i++) {
                SlotPosition slot = layout.slots().get(i);
                coordinates[i * 2] = slot.x();
                coordinates[i * 2 + 1] = slot.y();
            }
            entry.putIntArray("SlotPositions", coordinates);
            if (memory.partnerPos() != null) {
                entry.putLong("Partner", memory.partnerPos().asLong());
            }
            if (registries != null) {
                ListTag itemList = new ListTag();
                for (int k = 0; k < memory.size(); k++) {
                    ItemStack stack = memory.items().get(k);
                    if (stack.isEmpty()) {
                        continue;
                    }
                    int count = stack.getCount();
                    // ItemStack.CODEC 只接受 1 至 99，升级扩容后可以超过此上限。
                    ItemStack encodable = count > 99 ? stack.copyWithCount(1) : stack;
                    if (!(encodable.save(registries) instanceof CompoundTag itemTag)) {
                        continue;
                    }
                    if (count > 99) {
                        itemTag.putInt("OversizedCount", count);
                    }
                    itemTag.putInt("Slot", k);
                    itemList.add(itemTag);
                }
                entry.put("Items", itemList);
            }
            entries.add(entry);
        }
        root.put("Entries", entries);

        Path file = sectionFile(sectionKey);
        Files.createDirectories(file.getParent());
        NbtIo.writeCompressed(root, file);
    }

    /** 取注册表访问器；不在客户端世界时返回 null。 */
    @Nullable
    private static HolderLookup.Provider registryProvider() {
        ClientLevel level = Minecraft.getInstance().level;
        return level == null ? null : level.registryAccess();
    }
}
