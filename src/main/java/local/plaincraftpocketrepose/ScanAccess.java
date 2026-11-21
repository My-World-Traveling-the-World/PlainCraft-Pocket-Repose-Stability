package local.plaincraftpocketrepose;

import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** 把空区块和坏槽位的边界策略独立出来，离线测试能实际触发故障而不依赖游戏静态初始化。 */
public final class ScanAccess {
    private ScanAccess() { }

    public static <C, K, V> Map<K, V> blockEntities(C chunk, Function<C, Map<K, V>> read) {
        return chunk == null ? Map.of() : read.apply(chunk);
    }

    public static <T> T containerSlot(Supplier<T> read, T empty, Consumer<RuntimeException> failure) {
        try {
            return read.get();
        } catch (RuntimeException exception) {
            // 只跳过当前坏槽位；正常空槽和异常必须能由计数及限频告警区分。
            failure.accept(exception);
            return empty;
        }
    }
}
