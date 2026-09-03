package local.plaincraftpocketrepose;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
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

    private PocketReposeScanLimiter() {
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
                "Pocket Repose bounded scan: scans={}, playerRegions={}, results={}, emptyDimensionsSkipped={}, radius={}.",
                scans,
                PLAYER_REGIONS.get(),
                RESULTS.get(),
                SKIPPED_EMPTY_DIMENSIONS.get(),
                (int) HORIZONTAL_RADIUS
        );
    }
}
