package local.plaincraftpocketrepose;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** 验证生产适配器实际使用的故障策略，不能靠空集合遍历或非负计数断言蒙混过关。 */
class ScanAccessTest {
    @Test void readyChunkKeepsOriginalMap() {
        Map<String, Integer> original = Map.of("手提箱", 7);
        assertSame(original, ScanAccess.blockEntities("ready", chunk -> original));
    }

    @Test void absentChunkDoesNotDereferenceReader() {
        AtomicInteger reads = new AtomicInteger();
        Map<String, Integer> result = ScanAccess.blockEntities(null, chunk -> {
            reads.incrementAndGet();
            throw new AssertionError("未就绪区块不应读取方块实体");
        });
        assertEquals(Map.of(), result);
        assertEquals(0, reads.get());
    }

    @Test void healthySlotPreservesValueAndReadsOnce() {
        AtomicInteger reads = new AtomicInteger();
        Object expected = new Object();
        Object result = ScanAccess.containerSlot(() -> {
            reads.incrementAndGet();
            return expected;
        }, new Object(), failure -> fail(failure));
        assertSame(expected, result);
        assertEquals(1, reads.get());
    }

    @Test void normalEmptySlotDoesNotReportFailure() {
        Object empty = new Object();
        assertSame(empty, ScanAccess.containerSlot(() -> empty, empty, failure -> fail(failure)));
    }

    @Test void brokenSlotReportsExactFailureAndFollowingSlotStillWorks() {
        Object empty = new Object();
        Object suitcase = new Object();
        RuntimeException expected = new IllegalStateException("非法战利品容器");
        ArrayList<RuntimeException> failures = new ArrayList<>();
        Object first = ScanAccess.containerSlot(() -> { throw expected; }, empty, failures::add);
        Object second = ScanAccess.containerSlot(() -> suitcase, empty, failures::add);
        assertSame(empty, first);
        assertSame(suitcase, second);
        assertEquals(1, failures.size());
        assertSame(expected, failures.getFirst());
    }

    @Test void fatalErrorsAreNotSwallowedAsAnEmptySlot() {
        AssertionError fatal = new AssertionError("不是可跳过的容器异常");
        assertSame(fatal, assertThrows(AssertionError.class,
                () -> ScanAccess.containerSlot(() -> { throw fatal; }, new Object(), failure -> fail(failure))));
    }
}
