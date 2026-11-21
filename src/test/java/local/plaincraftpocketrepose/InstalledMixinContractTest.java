package local.plaincraftpocketrepose;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarFile;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 直接读取上游安装件和最终intermediary成品；普通编译不会验证第三方方法名，
 * 因而必须检查每个重映射注入点确实存在且恰好一次。这里不冒充游戏内Mixin应用测试。
 */
class InstalledMixinContractTest {
    private static final String PREFIX = "local/plaincraftpocketrepose/";
    private static final String REDIRECT = "Lorg/spongepowered/asm/mixin/injection/Redirect;";
    private static final String LEVEL = "net/minecraft/class_3218";
    private static final String CHUNK = "net/minecraft/class_2818";
    private static final String CONTAINER = "net/minecraft/class_1263";
    private static final List<String> CALLS = List.of(
            "L" + LEVEL + ";method_8497(II)L" + CHUNK + ";",
            "L" + CHUNK + ";method_12214()Ljava/util/Map;",
            "L" + CONTAINER + ";method_5438(I)Lnet/minecraft/class_1799;");

    @Test void packagedMetadataPinsVerifiedUpstreamAndRegistersBothMixins() throws IOException {
        try (JarFile jar = new JarFile(System.getProperty("patch.jar"))) {
            var metadata = JsonParser.parseString(new String(jar.getInputStream(
                    jar.getJarEntry("fabric.mod.json")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8))
                    .getAsJsonObject();
            assertEquals("1.5.4-1.21.1", metadata.getAsJsonObject("depends").get("pocket-repose").getAsString());
            assertEquals("plaincraft-pocket-repose-stability.mixins.json",
                    metadata.getAsJsonArray("mixins").get(0).getAsString());
            var config = JsonParser.parseString(new String(jar.getInputStream(
                    jar.getJarEntry("plaincraft-pocket-repose-stability.mixins.json")).readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            assertTrue(config.get("required").getAsBoolean());
            assertEquals(1, config.getAsJsonObject("injectors").get("defaultRequire").getAsInt());
            assertEquals(List.of("PocketReposeMixin", "SuitcaseFinderMixin"),
                    config.getAsJsonArray("mixins").asList().stream().map(v -> v.getAsString()).toList());
        }
    }

    @Test void mobReturnHasThreeRequiredMappedRedirects() throws IOException {
        verify("PocketReposeMixin", "net/bennyboops/modid/PocketRepose", "findSuitcaseAndTeleportMob");
    }

    @Test void playerReturnHasThreeRequiredMappedRedirects() throws IOException {
        verify("SuitcaseFinderMixin", "net/bennyboops/modid/data/SuitcaseFinder", "findContainer");
    }

    @Test void productionChunkAdapterNeverCallsBlockingGetChunk() throws IOException {
        ClassNode helper = patchClass(PREFIX + "PocketReposeScanLimiter");
        MethodNode method = helper.methods.stream().filter(m -> m.name.equals("nonBlockingChunk"))
                .findFirst().orElseThrow();
        List<MethodInsnNode> calls = calls(method);
        // getChunkNow的生产intermediary名字；不能拿自制夹具代替Minecraft适配器检查。
        assertEquals(1, calls.stream().filter(c -> c.owner.equals("net/minecraft/class_3215")
                && c.name.equals("method_21730") && c.desc.equals("(II)L" + CHUNK + ";")).count());
        assertEquals(0, calls.stream().filter(c -> c.name.equals("method_8497")).count());
    }

    @Test void productionAdaptersUseTestedSafetyPolicy() throws IOException {
        ClassNode helper = patchClass(PREFIX + "PocketReposeScanLimiter");
        for (String[] mapping : List.of(new String[]{"safeBlockEntities", "blockEntities"},
                new String[]{"safeContainerStack", "containerSlot"})) {
            MethodNode method = helper.methods.stream().filter(m -> m.name.equals(mapping[0]))
                    .findFirst().orElseThrow();
            assertEquals(1, calls(method).stream().filter(c -> c.owner.equals(PREFIX + "ScanAccess")
                    && c.name.equals(mapping[1])).count());
        }
    }

    private static void verify(String mixinName, String targetName, String targetMethod) throws IOException {
        ClassNode mixin = patchClass(PREFIX + "mixin/" + mixinName);
        ClassNode target = readClass(Path.of(System.getProperty("upstream.jar")), targetName);
        List<MethodNode> methods = target.methods.stream().filter(m -> m.name.equals(targetMethod)).toList();
        assertEquals(1, methods.size(), "上游方法被删除或重载，必须重新评估适配");
        AnnotationNode mixinAnnotation = annotation(mixin.invisibleAnnotations,
                "Lorg/spongepowered/asm/mixin/Mixin;");
        @SuppressWarnings("unchecked")
        List<Type> mixinTargets = (List<Type>) value(mixinAnnotation, "value");
        assertEquals(List.of(Type.getObjectType(targetName)), mixinTargets);
        List<MethodNode> redirects = mixin.methods.stream()
                .filter(m -> findAnnotation(m.visibleAnnotations, REDIRECT) != null).toList();
        assertEquals(3, redirects.size(), "两条返程路径都必须保护区块、空区块和坏槽位");
        java.util.Set<String> found = new java.util.HashSet<>();
        for (MethodNode redirect : redirects) {
            AnnotationNode injection = annotation(redirect.visibleAnnotations, REDIRECT);
            assertEquals(List.of(targetMethod), value(injection, "method"));
            assertEquals(1, value(injection, "require"));
            assertEquals(1, value(injection, "allow"));
            AnnotationNode location = (AnnotationNode) value(injection, "at");
            assertEquals("INVOKE", value(location, "value"));
            String at = (String) value(location, "target");
            assertTrue(CALLS.contains(at), "注入点没有映射到实际安装件：" + at);
            assertTrue(found.add(at), "不能重复测同一个注入点冒充三项覆盖");
            assertEquals(1, calls(methods.getFirst()).stream().filter(c -> selector(c).equals(at)).count(),
                    "上游实际字节码中必须恰好有一个目标调用：" + at);
            List<MethodInsnNode> delegates = calls(redirect).stream()
                    .filter(c -> c.owner.equals(PREFIX + "PocketReposeScanLimiter")).toList();
            assertEquals(1, delegates.size());
            String expectedHelper = at.contains("method_8497") ? "nonBlockingChunk"
                    : at.contains("method_12214") ? "safeBlockEntities" : "safeContainerStack";
            assertEquals(expectedHelper, delegates.getFirst().name);
            // Redirect静态处理器要显式接收原调用的owner，返回类型、参数也必须匹配。
            MethodInsnNode original = calls(methods.getFirst()).stream()
                    .filter(c -> selector(c).equals(at)).findFirst().orElseThrow();
            String descriptor = "(L" + original.owner + ";" + original.desc.substring(1);
            assertEquals(descriptor, redirect.desc);
        }
        assertEquals(java.util.Set.copyOf(CALLS), found);
    }

    private static String selector(MethodInsnNode call) {
        return "L" + call.owner + ";" + call.name + call.desc;
    }

    private static List<MethodInsnNode> calls(MethodNode method) {
        return java.util.Arrays.stream(method.instructions.toArray())
                .filter(MethodInsnNode.class::isInstance).map(MethodInsnNode.class::cast).toList();
    }

    private static AnnotationNode findAnnotation(List<AnnotationNode> annotations, String descriptor) {
        return annotations == null ? null : annotations.stream().filter(a -> a.desc.equals(descriptor))
                .findFirst().orElse(null);
    }

    private static AnnotationNode annotation(List<AnnotationNode> annotations, String descriptor) {
        AnnotationNode result = findAnnotation(annotations, descriptor);
        assertNotNull(result, "缺少注解：" + descriptor);
        return result;
    }

    private static Object value(AnnotationNode annotation, String key) {
        for (int i = 0; i < annotation.values.size(); i += 2) {
            if (annotation.values.get(i).equals(key)) return annotation.values.get(i + 1);
        }
        fail("缺少注解属性：" + key);
        return null;
    }

    private static ClassNode patchClass(String name) throws IOException {
        return readClass(Path.of(System.getProperty("patch.jar")), name);
    }

    private static ClassNode readClass(Path path, String name) throws IOException {
        try (JarFile jar = new JarFile(path.toFile())) {
            var entry = jar.getJarEntry(name + ".class");
            assertNotNull(entry, "缺少真实类：" + name);
            ClassNode result = new ClassNode();
            new ClassReader(jar.getInputStream(entry).readAllBytes()).accept(result, 0);
            return result;
        }
    }
}
