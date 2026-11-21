package local.plaincraftpocketrepose.mixin;

import java.util.Map;
import local.plaincraftpocketrepose.PocketReposeScanLimiter;
import net.bennyboops.modid.PocketRepose;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PocketRepose.class)
public abstract class PocketReposeMixin {
    /**
     * 新版周期扫描已由事件追踪取代，但生物返程时仍查周边容器；
     * 已加载不代表已就绪，不能在此等待异步生成完成。
     */
    @Redirect(
            method = "findSuitcaseAndTeleportMob",
            require = 1, expect = 1, allow = 1,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;getChunk(II)Lnet/minecraft/world/level/chunk/LevelChunk;"
            )
    )
    private static LevelChunk plaincraft$nonBlockingChunkScan(ServerLevel level, int chunkX, int chunkZ) {
        return PocketReposeScanLimiter.nonBlockingChunk(level, chunkX, chunkZ);
    }

    /**
     * 未就绪区块本次查找跳过，防止非阻塞读取返回null后在原调用点崩溃。
     */
    @Redirect(
            method = "findSuitcaseAndTeleportMob",
            require = 1, expect = 1, allow = 1,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/chunk/LevelChunk;getBlockEntities()Ljava/util/Map;"
            )
    )
    private static Map<BlockPos, BlockEntity> plaincraft$safeChunkBlockEntities(LevelChunk chunk) {
        return PocketReposeScanLimiter.safeBlockEntities(chunk);
    }

    @Redirect(
            // 保护的是箱子槽位，不改玩家背包或手提箱匹配、传送结果。
            method = "findSuitcaseAndTeleportMob",
            require = 1, expect = 1, allow = 1,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/Container;getItem(I)Lnet/minecraft/world/item/ItemStack;"
            )
    )
    private static ItemStack plaincraft$safePocketReposeContainerStack(Container container, int slot) {
        return PocketReposeScanLimiter.safeContainerStack(container, slot);
    }
}
