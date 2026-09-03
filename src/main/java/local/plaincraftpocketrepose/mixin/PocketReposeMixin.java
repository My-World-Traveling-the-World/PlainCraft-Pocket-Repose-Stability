package local.plaincraftpocketrepose.mixin;

import java.util.List;
import java.util.function.Predicate;
import local.plaincraftpocketrepose.PocketReposeScanLimiter;
import net.bennyboops.modid.PocketRepose;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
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
