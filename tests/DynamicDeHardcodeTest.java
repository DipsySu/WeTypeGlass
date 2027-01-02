package io.github.wetypeglass;

import android.graphics.Rect;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 验证三层去硬编码核心纯逻辑：
 * 1. KeySpec 键帽语义分类与布局指纹；
 * 2. KeyLayoutMap 12-bit 双值打包/解包无损精度与不透明 Alpha 约束；
 * 3. SelfDrawSchema 对完全随机混淆宿主类的零硬编码动态探测。
 */
public final class DynamicDeHardcodeTest {
    static final class MockKeyData {
        String id;
        Integer type;
        Boolean isVisible;

        MockKeyData(String id, Integer type, Boolean isVisible) {
            this.id = id;
            this.type = type;
            this.isVisible = isVisible;
        }
    }

    static final class ObfuscatedKeyNode {
        @SuppressWarnings("unused")
        final Rect touchZone;
        final Rect visualCap;
        String currentSkin = "initial";
        final MockKeyData meta;

        ObfuscatedKeyNode(Rect touchZone, Rect visualCap, MockKeyData meta) {
            this.touchZone = touchZone;
            this.visualCap = visualCap;
            this.meta = meta;
        }

        @SuppressWarnings("unused")
        private void mutatePaintState(String next) {
            currentSkin = next;
        }
    }

    static final class ObfuscatedVisibleEntry {
        final String id;
        final Rect bounds;

        ObfuscatedVisibleEntry(String id, Rect bounds) {
            this.id = id;
            this.bounds = bounds;
        }
    }

    static final class ObfuscatedKeyboardHost {
        final Map<String, ObfuscatedKeyNode> table = new HashMap<>();
        private ObfuscatedKeyNode enterNode;

        ObfuscatedKeyboardHost() {
            String[] ids = {"q", "w", "e", "r", "t", "y", "delete", "space", "enter", "hidden_key"};
            for (int i = 0; i < ids.length; i++) {
                int x = (i % 5) * 200;
                int y = (i / 5) * 180;
                Rect touch = new Rect(x, y, x + 200, y + 180);
                Rect visual = new Rect(x + 12, y + 10, x + 188, y + 170);
                boolean vis = !"hidden_key".equals(ids[i]);
                ObfuscatedKeyNode node = new ObfuscatedKeyNode(
                        touch, visual, new MockKeyData(ids[i], i >= 6 ? 2 : 1, vis));
                table.put(ids[i], node);
                if ("enter".equals(ids[i])) enterNode = node;
            }
        }

        public List<ObfuscatedVisibleEntry> getVisibleKeyLayoutItems() {
            java.util.ArrayList<ObfuscatedVisibleEntry> out = new java.util.ArrayList<>();
            for (Map.Entry<String, ObfuscatedKeyNode> e : table.entrySet()) {
                if (!"hidden_key".equals(e.getKey())) {
                    out.add(new ObfuscatedVisibleEntry(e.getKey(), e.getValue().touchZone));
                }
            }
            return out;
        }

        public ObfuscatedKeyNode getActionButton() {
            return enterNode;
        }
    }

    public static void main(String[] args) {
        testKeyClassificationAndHash();
        testPackPair12Precision();
        testSelfDrawSchemaDiscovery();
        System.out.println("Passed: KeySpec classification/hash, 12-bit KeyLayoutMap packing, and zero-hardcode SelfDrawSchema discovery");
    }

    private static void testKeyClassificationAndHash() {
        if (KeySpec.classifyKey("q", 1, false, 96, 130, 1080) != KeySpec.KIND_LETTER) {
            throw new AssertionError("letter key");
        }
        if (KeySpec.classifyKey("delete", 2, false, 140, 130, 1080) != KeySpec.KIND_DELETE) {
            throw new AssertionError("delete key");
        }
        if (KeySpec.classifyKey("enter", 2, true, 180, 130, 1080) != KeySpec.KIND_ACTION) {
            throw new AssertionError("action key");
        }
        if (KeySpec.classifyKey("space", 1, false, 400, 130, 1080) != KeySpec.KIND_SPACE) {
            throw new AssertionError("space key");
        }
        if (KeySpec.classifyKey("shift", 2, false, 140, 130, 1080) != KeySpec.KIND_MODIFIER) {
            throw new AssertionError("modifier key");
        }
        List<KeySpec> a = Arrays.asList(
                new KeySpec(10, 20, 110, 160, KeySpec.KIND_LETTER, "q", true),
                new KeySpec(120, 20, 220, 160, KeySpec.KIND_LETTER, "w", true));
        List<KeySpec> b = Arrays.asList(
                new KeySpec(10, 20, 110, 160, KeySpec.KIND_LETTER, "q", true),
                new KeySpec(121, 20, 220, 160, KeySpec.KIND_LETTER, "w", true));
        if (KeySpec.layoutHash(a, 1080, 800) == KeySpec.layoutHash(b, 1080, 800)) {
            throw new AssertionError("layout hash must reflect 1px change");
        }
    }

    private static void testPackPair12Precision() {
        int[] samples = {0, 1, 15, 16, 255, 256, 638, 777, 1080, 1440, 2047, 2048, 4094, 4095};
        for (int a : samples) {
            for (int b : samples) {
                int packed = KeyLayoutMap.packPair12(a, b);
                if ((packed >>> 24) != 0xFF) throw new AssertionError("alpha must stay opaque 0xFF");
                if (KeyLayoutMap.unpackFirst12(packed) != a || KeyLayoutMap.unpackSecond12(packed) != b) {
                    throw new AssertionError("round-trip failed for " + a + "," + b);
                }
            }
        }
    }

    private static void testSelfDrawSchemaDiscovery() {
        ObfuscatedKeyboardHost host = new ObfuscatedKeyboardHost();
        SelfDrawSchema schema = SelfDrawSchema.discover(host, 1080, 800);
        if (schema == null) throw new AssertionError("failed to discover obfuscated schema");
        if (!"visualCap".equals(schema.drawRectField.getName())) {
            throw new AssertionError("should pick smaller visualCap rect, got " + schema.drawRectField.getName());
        }
        if (schema.stateField == null || !"currentSkin".equals(schema.stateField.getName())) {
            throw new AssertionError("failed to find initial/press state field");
        }
        if (schema.paintSetters.size() != 1 || !"mutatePaintState".equals(schema.paintSetters.get(0).getName())) {
            throw new AssertionError("failed to find private void(String) paint setter");
        }
        Map<String, Object> visible = schema.readVisibleKeys(host, 1080, 800);
        if (visible.size() != 9 || visible.containsKey("hidden_key")) {
            throw new AssertionError("visible key filter failed: " + visible.keySet());
        }
        Object del = visible.get("delete");
        if (del == null || schema.isPressed(del)) throw new AssertionError("initial delete must not be pressed");
        ((ObfuscatedKeyNode) del).currentSkin = "press";
        if (!schema.isPressed(del)) throw new AssertionError("pressed delete must be detected");
        if (schema.readActionButton(host) != visible.get("enter")) {
            throw new AssertionError("action button mismatch");
        }
        if (!SelfDrawSchema.hasMapField(ObfuscatedKeyboardHost.class)) {
            throw new AssertionError("keyboard class should report hasMapField=true");
        }
        if (SelfDrawSchema.hasMapField(ObfuscatedKeyNode.class)) {
            throw new AssertionError("non-map class should report hasMapField=false");
        }
        if (KeyLayoutMap.GRID_W < 320) {
            throw new AssertionError("key grid width should support ultra-wide tablets (>=3200px)");
        }
    }
}
