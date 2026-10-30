package local.plaincraftpocketrepose.mixin;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import local.plaincraftpocketrepose.PocketReposeScanLimiter;
import net.bennyboops.modid.PocketRepose;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PocketRepose.class)
public abstract class PocketReposeMixin {
    private static final Logger PLAINCRAFT_LOGGER = LoggerFactory.getLogger("PlainCraft Pocket Repose Stability");
    private static long plaincraft$lastWarnNanos;

    @Redirect(
            method = "lambda$onInitialize$4",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"
            )
    )
    private static <T extends Entity> List<T> plaincraft$boundDroppedSuitcaseScan(
            ServerLevel level,
            Class<T> entityClass,
            AABB ignoredWorldBorder,
            Predicate<? super T> predicate
    ) {
        return PocketReposeScanLimiter.nearbyLoadedEntities(level, entityClass, predicate);
    }

    /**
     * 0.1.2 核心修复：把 Pocket Repose 的阻塞式 {@code ServerLevel.getChunk(int,int)}
     * 换成非阻塞的 {@code ServerChunkCache.getChunkNow(int,int)}。
     *
     * <p>真机 25 帧栈实证：{@code PocketRepose.lambda$onInitialize$4} → {@code Level.getChunk}
     * → {@code ServerChunkCache.getChunkBlocking} → {@code LockSupport.parkNanos}，
     * 导致 {@code Can't keep up! Running 14147ms or 282 ticks behind}。
     * 每 5 秒扫玩家周围 17×17=289 个区块，其中「已加载但尚未生成完成」的区块会让主线程死等。</p>
     *
     * <p>改成非阻塞后，未就绪的区块本轮跳过（最多延迟 5 秒被下一轮扫到），
     * 服务端 tick 不再被阻塞。</p>
     */
    @Redirect(
            method = "lambda$onInitialize$4",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;getChunk(II)Lnet/minecraft/world/level/chunk/LevelChunk;"
            )
    )
    private static LevelChunk plaincraft$nonBlockingChunkScan(ServerLevel level, int chunkX, int chunkZ) {
        return PocketReposeScanLimiter.nonBlockingChunk(level, chunkX, chunkZ);
    }

    /**
     * 0.1.2 配套：上面可能返回 {@code null}，而原代码紧接着调用
     * {@code chunk.getBlockEntities()} ⇒ 这里兜底成空表，避免 NPE。
     *
     * <p>注意 owner 是 {@code LevelChunk}（intermediary {@code class_2818}）而非
     * {@code ChunkAccess} —— {@code getBlockEntities()} 定义在 {@code LevelChunk} 上。</p>
     */
    @Redirect(
            method = "lambda$onInitialize$4",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/chunk/LevelChunk;getBlockEntities()Ljava/util/Map;"
            )
    )
    private static Map<BlockPos, BlockEntity> plaincraft$safeChunkBlockEntities(LevelChunk chunk) {
        return PocketReposeScanLimiter.safeBlockEntities(chunk);
    }

    @Redirect(
            method = "scanContainerForSuitcases",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/Container;getItem(I)Lnet/minecraft/world/item/ItemStack;"
            )
    )
    private static ItemStack plaincraft$safePocketReposeContainerStack(Container container, int slot) {
        try {
            return container.getItem(slot);
        } catch (RuntimeException exception) {
            long now = System.nanoTime();
            if (now - plaincraft$lastWarnNanos > 30_000_000_000L) {
                plaincraft$lastWarnNanos = now;
                PLAINCRAFT_LOGGER.warn(
                        "Skipped one Pocket Repose background container slot scan to prevent a server crash: {}",
                        exception.toString()
                );
            }
            return ItemStack.EMPTY;
        }
    }
}
