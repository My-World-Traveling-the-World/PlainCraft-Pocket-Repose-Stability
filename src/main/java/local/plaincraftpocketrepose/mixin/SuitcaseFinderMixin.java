package local.plaincraftpocketrepose.mixin;

import java.util.Map;
import local.plaincraftpocketrepose.PocketReposeScanLimiter;
import net.bennyboops.modid.data.SuitcaseFinder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 玩家返程新增了独立查找器，必须和生物返程同时保护，避免只修启动却遗漏另一条读箱路径。 */
@Mixin(SuitcaseFinder.class)
public abstract class SuitcaseFinderMixin {
    @Redirect(method = "findContainer", require = 1, expect = 1, allow = 1,
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;getChunk(II)Lnet/minecraft/world/level/chunk/LevelChunk;"))
    private static LevelChunk plaincraft$nonBlockingChunkScan(ServerLevel level, int x, int z) {
        return PocketReposeScanLimiter.nonBlockingChunk(level, x, z);
    }

    @Redirect(method = "findContainer", require = 1, expect = 1, allow = 1,
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/chunk/LevelChunk;getBlockEntities()Ljava/util/Map;"))
    private static Map<BlockPos, BlockEntity> plaincraft$safeChunkBlockEntities(LevelChunk chunk) {
        return PocketReposeScanLimiter.safeBlockEntities(chunk);
    }

    @Redirect(method = "findContainer", require = 1, expect = 1, allow = 1,
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/Container;getItem(I)Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack plaincraft$safeContainerStack(Container container, int slot) {
        return PocketReposeScanLimiter.safeContainerStack(container, slot);
    }
}
