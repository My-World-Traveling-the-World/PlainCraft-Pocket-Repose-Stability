package local.plaincraftpocketrepose;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PocketReposeScanLimiter {
    private static final Logger LOGGER = LoggerFactory.getLogger("PlainCraft Pocket Repose Stability");
    private static final double HORIZONTAL_RADIUS = 128.0D;
    private static final AtomicLong SCANS = new AtomicLong();
    private static final AtomicLong SKIPPED_EMPTY_DIMENSIONS = new AtomicLong();
    private static final AtomicLong PLAYER_REGIONS = new AtomicLong();
    private static final AtomicLong RESULTS = new AtomicLong();
    /** 0.1.2 新增：因区块未就绪而跳过的方块实体扫描次数。 */
    private static final AtomicLong SKIPPED_NOT_READY_CHUNKS = new AtomicLong();

    private PocketReposeScanLimiter() {
    }

    /**
     * 0.1.2 修复：把 Pocket Repose 的【阻塞式】区块读取换成【非阻塞】。
     *
     * <p><b>真机事故（2026-09-19 00:02，新存档跑图）</b>：服务端 tick 反复被卡死，
     * 日志出现 {@code Can't keep up! ... Running 14147ms or 282 ticks behind}，
     * 表现为「地形出来了但 Voxy LOD 不出来」+ CPU/GPU 占用剧烈波动。</p>
     *
     * <p><b>取证（25 帧完整线程栈，jcmd Thread.print）</b>：
     * <pre>
     *   ServerChunkCache.getChunkBlocking
     *     → ServerChunkCache.getChunk（经 C2ME wrapMethod$...$instrumentGetChunk）
     *       → Level.getChunk(4 参) → Level.getChunk(int,int)
     *         → net.bennyboops.modid.PocketRepose.lambda$onInitialize$4   ← 调用者
     *           → ServerTickEvents.onEndTick → MinecraftServer tick 循环
     * </pre>
     * 12 次连续采样中有 7 次栈顶就是 {@code getChunkBlocking}。</p>
     *
     * <p><b>源码位置</b>（PocketRepose 1.3.2，每 100 tick 即 5 秒执行一次）：
     * <pre>
     *   for (cx = playerChunk.x - 8; cx &lt;= playerChunk.x + 8; cx++)        // 17
     *     for (cz = playerChunk.z - 8; cz &lt;= playerChunk.z + 8; cz++) {    // 17 ⇒ 289 个区块
     *       if (world.hasChunk(cx, cz)) {                 // method_8393：仅表示「已加载」
     *         ChunkAccess chunk = world.getChunk(cx, cz); // method_8497：★ 会阻塞等待生成
     *         for (BlockEntity be : chunk.getBlockEntities().values()) ...  // method_12214
     *       }
     *     }
     * </pre>
     * {@code hasChunk} 为真【不代表】区块已生成完成 —— 而 C2ME 把生成异步化后，
     * 「已加载但未就绪」的时间窗口从原版的极短拉长到数秒，于是主线程在
     * {@code getChunk} 上 parkNanos 死等。这也是「Chunky 预生成时不卡、跑图时卡」的原因：
     * Chunky 期间玩家周围的 289 个区块早已生成完，{@code getChunk} 立即返回。</p>
     *
     * <p><b>修法</b>：改用 {@code ServerChunkCache.getChunkNow}（非阻塞）—— 区块未就绪就
     * 返回 {@code null}，本次扫描跳过它。手提箱的位置追踪最多延迟到 5 秒后的下一轮扫描，
     * 但服务端 tick 不再被阻塞。配套的 {@link #safeBlockEntities} 处理 {@code null}。</p>
     */
    public static LevelChunk nonBlockingChunk(ServerLevel level, int chunkX, int chunkZ) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
        if (chunk == null) {
            SKIPPED_NOT_READY_CHUNKS.incrementAndGet();
        }
        return chunk;
    }

    /**
     * 0.1.2 新增：{@link #nonBlockingChunk} 可能返回 {@code null}，而原代码会直接调用
     * {@code chunk.getBlockEntities()} ⇒ 必须在这里兜底成空表，避免 NPE 把服务端打崩。
     */
    public static Map<BlockPos, BlockEntity> safeBlockEntities(LevelChunk chunk) {
        return chunk == null ? Map.of() : chunk.getBlockEntities();
    }

    public static <T extends Entity> List<T> nearbyLoadedEntities(
            ServerLevel level,
            Class<T> entityClass,
            Predicate<? super T> predicate
    ) {
        long scans = SCANS.incrementAndGet();
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) {
            SKIPPED_EMPTY_DIMENSIONS.incrementAndGet();
            logPeriodically(scans);
            return Collections.emptyList();
        }

        Set<T> unique = new LinkedHashSet<>();
        double minY = level.getMinBuildHeight();
        double maxY = level.getMaxBuildHeight();
        for (ServerPlayer player : players) {
            AABB region = new AABB(
                    player.getX() - HORIZONTAL_RADIUS,
                    minY,
                    player.getZ() - HORIZONTAL_RADIUS,
                    player.getX() + HORIZONTAL_RADIUS,
                    maxY,
                    player.getZ() + HORIZONTAL_RADIUS
            );
            unique.addAll(level.getEntitiesOfClass(entityClass, region, predicate));
            PLAYER_REGIONS.incrementAndGet();
        }

        RESULTS.addAndGet(unique.size());
        logPeriodically(scans);
        return new ArrayList<>(unique);
    }

    private static void logPeriodically(long scans) {
        if (scans != 1L && scans % 3_000L != 0L) {
            return;
        }
        LOGGER.info(
                "Pocket Repose bounded scan: scans={}, playerRegions={}, results={}, emptyDimensionsSkipped={}, notReadyChunksSkipped={}, radius={}.",
                scans,
                PLAYER_REGIONS.get(),
                RESULTS.get(),
                SKIPPED_EMPTY_DIMENSIONS.get(),
                SKIPPED_NOT_READY_CHUNKS.get(),
                (int) HORIZONTAL_RADIUS
        );
    }
}
