package local.plaincraftpocketrepose;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 新版按需查箱只读取已就绪区块，避免把过去的后台阻塞转移到返程交互。 */
public final class PocketReposeScanLimiter {
    private static final Logger LOGGER = LoggerFactory.getLogger("PlainCraft Pocket Repose Stability");
    private static final AtomicLong SKIPPED_NOT_READY_CHUNKS = new AtomicLong();
    private static final AtomicLong FAILED_CONTAINER_SLOTS = new AtomicLong();

    private PocketReposeScanLimiter() { }

    public static LevelChunk nonBlockingChunk(ServerLevel level, int chunkX, int chunkZ) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
        if (chunk == null) {
            long count = SKIPPED_NOT_READY_CHUNKS.incrementAndGet();
            // 首次和稀疏累计日志能辨认未就绪跳过，不能每列打印拖慢主线程。
            if (count == 1 || count % 4096 == 0) {
                LOGGER.info("[手提箱查找] 跳过尚未就绪区块，累计={}，本次区块=({}, {})；可待加载完成后重试。",
                        count, chunkX, chunkZ);
            }
        }
        return chunk;
    }

    public static Map<BlockPos, BlockEntity> safeBlockEntities(LevelChunk chunk) {
        return ScanAccess.blockEntities(chunk, LevelChunk::getBlockEntities);
    }

    public static ItemStack safeContainerStack(Container container, int slot) {
        return ScanAccess.containerSlot(() -> container.getItem(slot), ItemStack.EMPTY, exception -> {
            long count = FAILED_CONTAINER_SLOTS.incrementAndGet();
            // 故障必须留痕，但大型容器连续坏槽位只记首次和每千次，避免日志放大。
            if (count == 1 || count % 1024 == 0) {
                LOGGER.warn("[手提箱查找] 容器槽位读取失败，已跳过本槽，累计={}，类型={}，槽位={}，原因={}",
                        count, container.getClass().getName(), slot, exception.toString());
            }
        });
    }
}
