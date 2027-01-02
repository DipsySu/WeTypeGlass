package io.github.wetypeglass;

import android.graphics.Rect;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 自绘键盘的运行时反射结构解析器（零混淆类名/字段名/方法名硬编码）：
 * 通过实例数据特征（Map<String, Key>、面积最小的视觉绘制 Rect、值含 "normal"/"press" 的状态 String、
 * 含 id/type 的 KeyData Bean、以及 void(String) 状态设置方法）自动发现宿主自绘键盘契约。
 */
final class SelfDrawSchema {
    final Class<?> keyboardClass;
    final Class<?> keyClass;
    final Field keyMapField;
    final Field drawRectField;
    final Field stateField;
    final Field keyDataField;
    final Field dataIdField;
    final Field dataTypeField;
    final Field dataVisibleField;
    final Method visibleItemsMethod;
    final Method actionButtonMethod;
    final List<Method> paintSetters;

    private SelfDrawSchema(Class<?> keyboardClass, Class<?> keyClass, Field keyMapField,
                           Field drawRectField, Field stateField, Field keyDataField,
                           Field dataIdField, Field dataTypeField, Field dataVisibleField,
                           Method visibleItemsMethod, Method actionButtonMethod,
                           List<Method> paintSetters) {
        this.keyboardClass = keyboardClass;
        this.keyClass = keyClass;
        this.keyMapField = keyMapField;
        this.drawRectField = drawRectField;
        this.stateField = stateField;
        this.keyDataField = keyDataField;
        this.dataIdField = dataIdField;
        this.dataTypeField = dataTypeField;
        this.dataVisibleField = dataVisibleField;
        this.visibleItemsMethod = visibleItemsMethod;
        this.actionButtonMethod = actionButtonMethod;
        this.paintSetters = Collections.unmodifiableList(paintSetters);
    }

    /** 快速结构检查：判断类继承链中是否存在非静态 Map 字段，供结构级负缓存过滤非键盘 View。 */
    static boolean hasMapField(Class<?> cls) {
        if (cls == null) return false;
        for (Class<?> c = cls; c != null && c != Object.class && !c.getName().startsWith("android."); c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && Map.class.isAssignableFrom(f.getType())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 基于活体键盘实例动态探测其自绘键集合、绘制矩形、状态字段与绘制态写入方法。 */
    static SelfDrawSchema discover(Object keyboardView, int viewWidth, int viewHeight) {
        if (keyboardView == null || viewWidth <= 0 || viewHeight <= 0) return null;
        Class<?> kbClass = keyboardView.getClass();

        Field bestMapField = null;
        Map<?, ?> bestMap = null;
        Class<?> bestKeyClass = null;
        int bestCount = 0;

        for (Class<?> c = kbClass; c != null && c != Object.class && !c.getName().startsWith("android."); c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || !Map.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Object raw = f.get(keyboardView);
                    if (!(raw instanceof Map<?, ?> map) || map.size() < 6) continue;
                    Class<?> candidateKeyClass = inferKeyClass(map);
                    if (candidateKeyClass == null) continue;
                    if (findRectFields(candidateKeyClass).isEmpty()) continue;
                    if (map.size() > bestCount) {
                        bestCount = map.size();
                        bestMapField = f;
                        bestMap = map;
                        bestKeyClass = candidateKeyClass;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        if (bestMapField == null || bestMap == null || bestKeyClass == null) return null;

        List<Object> samples = collectSamples(bestMap, bestKeyClass);
        Field drawRect = chooseDrawRectField(bestKeyClass, samples, viewWidth, viewHeight);
        if (drawRect == null) return null;

        Field stateField = chooseStateField(bestKeyClass, samples);
        Field keyDataField = findKeyDataField(bestKeyClass);
        Field dataIdField = null;
        Field dataTypeField = null;
        Field dataVisibleField = null;
        if (keyDataField != null) {
            Class<?> dataClass = keyDataField.getType();
            dataIdField = findNamedField(dataClass, "id", String.class);
            dataTypeField = findNamedField(dataClass, "type", Integer.class);
            if (dataTypeField == null) dataTypeField = findNamedField(dataClass, "type", int.class);
            dataVisibleField = findNamedField(dataClass, "isVisible", Boolean.class);
            if (dataVisibleField == null) dataVisibleField = findNamedField(dataClass, "isVisible", boolean.class);
        }

        Method visibleItems = findVisibleItemsMethod(kbClass);
        Method actionButton = findActionButtonMethod(kbClass, bestKeyClass);
        List<Method> setters = findPaintSetters(bestKeyClass);

        return new SelfDrawSchema(kbClass, bestKeyClass, bestMapField, drawRect, stateField,
                keyDataField, dataIdField, dataTypeField, dataVisibleField,
                visibleItems, actionButton, setters);
    }

    /** 读取当前键盘的全部可见键对象（id -> keyInstance）。 */
    Map<String, Object> readVisibleKeys(Object keyboardView, int viewWidth, int viewHeight) {
        Map<String, Object> result = new HashMap<>();
        try {
            Object raw = keyMapField.get(keyboardView);
            if (!(raw instanceof Map<?, ?> map) || map.isEmpty()) return result;
            Set<String> visibleIds = readVisibleIdSet(keyboardView);
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String mapKey)) continue;
                Object keyObj = entry.getValue();
                if (keyObj == null || !keyClass.isInstance(keyObj)) continue;
                String id = readKeyId(keyObj, mapKey);
                if (visibleIds != null && !visibleIds.contains(id) && !visibleIds.contains(mapKey)) {
                    continue;
                }
                if (visibleIds == null && isExplicitlyHidden(keyObj)) {
                    continue;
                }
                Rect box = readDrawRect(keyObj);
                if (!isValidKeyRect(box, viewWidth, viewHeight)) continue;
                result.put(id, keyObj);
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    Rect readDrawRect(Object keyObj) {
        if (keyObj == null || drawRectField == null) return null;
        try {
            Object r = drawRectField.get(keyObj);
            return r instanceof Rect rect ? rect : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    boolean isPressed(Object keyObj) {
        if (keyObj == null || stateField == null) return false;
        try {
            return "press".equals(stateField.get(keyObj));
        } catch (Throwable ignored) {
            return false;
        }
    }

    Object readActionButton(Object keyboardView) {
        if (keyboardView == null || actionButtonMethod == null) return null;
        try {
            return actionButtonMethod.invoke(keyboardView);
        } catch (Throwable ignored) {
            return null;
        }
    }

    String readKeyId(Object keyObj, String fallback) {
        if (keyObj != null && keyDataField != null && dataIdField != null) {
            try {
                Object data = keyDataField.get(keyObj);
                if (data != null && dataIdField.get(data) instanceof String id && !id.isEmpty()) {
                    return id;
                }
            } catch (Throwable ignored) {
            }
        }
        return fallback == null ? "" : fallback;
    }

    Integer readKeyType(Object keyObj) {
        if (keyObj == null || keyDataField == null || dataTypeField == null) return null;
        try {
            Object data = keyDataField.get(keyObj);
            if (data == null) return null;
            Object v = dataTypeField.get(data);
            return v instanceof Integer n ? n : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private boolean isExplicitlyHidden(Object keyObj) {
        if (keyObj == null || keyDataField == null || dataVisibleField == null) return false;
        try {
            Object data = keyDataField.get(keyObj);
            if (data == null) return false;
            return Boolean.FALSE.equals(dataVisibleField.get(data));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private Set<String> readVisibleIdSet(Object keyboardView) {
        if (visibleItemsMethod == null) return null;
        try {
            Object raw = visibleItemsMethod.invoke(keyboardView);
            if (!(raw instanceof List<?> list) || list.isEmpty()) return null;
            Set<String> ids = new HashSet<>(list.size() * 2);
            Field itemIdField = null;
            for (Object item : list) {
                if (item == null) continue;
                if (item instanceof String s) {
                    if (!s.isEmpty()) ids.add(s);
                    continue;
                }
                if (itemIdField == null) {
                    itemIdField = findFirstStringField(item.getClass());
                }
                if (itemIdField != null && itemIdField.get(item) instanceof String s && !s.isEmpty()) {
                    ids.add(s);
                }
            }
            return ids.isEmpty() ? null : ids;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static boolean isValidKeyRect(Rect box, int viewWidth, int viewHeight) {
        if (box == null) return false;
        int w = box.right - box.left;
        int h = box.bottom - box.top;
        return w > 4 && h > 4
                && box.left >= -8 && box.top >= -8
                && box.right <= viewWidth + 8 && box.bottom <= viewHeight + 8;
    }

    private static Class<?> inferKeyClass(Map<?, ?> map) {
        Class<?> common = null;
        int checked = 0;
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String)) return null;
            Object v = entry.getValue();
            if (v == null) continue;
            Class<?> cls = v.getClass();
            String name = cls.getName();
            if (name.startsWith("java.") || name.startsWith("android.") || name.startsWith("kotlin.")) {
                return null;
            }
            if (common == null) common = cls;
            else if (common != cls) {
                while (common != null && !common.isAssignableFrom(cls)) {
                    common = common.getSuperclass();
                }
                if (common == null || common == Object.class) return null;
            }
            if (++checked >= 12) break;
        }
        return checked >= 6 ? common : null;
    }

    private static List<Object> collectSamples(Map<?, ?> map, Class<?> keyClass) {
        List<Object> samples = new ArrayList<>(Math.min(map.size(), 64));
        for (Object v : map.values()) {
            if (v != null && keyClass.isInstance(v)) {
                samples.add(v);
                if (samples.size() >= 64) break;
            }
        }
        return samples;
    }

    private static List<Field> findRectFields(Class<?> cls) {
        List<Field> out = new ArrayList<>();
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == Rect.class) {
                    f.setAccessible(true);
                    out.add(f);
                }
            }
        }
        return out;
    }

    /**
     * 宿主键对象同时持有触摸热区（紧贴无间隙）和视觉绘制框（内缩留缝隙）。
     * 在全部有效 Rect 字段中选择平均面积最小者，即精确的视觉键帽绘制矩形。
     */
    private static Field chooseDrawRectField(Class<?> keyClass, List<Object> samples,
                                             int viewWidth, int viewHeight) {
        List<Field> rectFields = findRectFields(keyClass);
        Field best = null;
        double bestAvgArea = Double.MAX_VALUE;
        int bestValid = 0;
        for (Field f : rectFields) {
            int valid = 0;
            double totalArea = 0;
            for (Object sample : samples) {
                try {
                    if (f.get(sample) instanceof Rect r && isValidKeyRect(r, viewWidth, viewHeight)) {
                        valid++;
                        totalArea += (double) (r.right - r.left) * (r.bottom - r.top);
                    }
                } catch (Throwable ignored) {
                }
            }
            if (valid < 4) continue;
            double avg = totalArea / valid;
            if (best == null || (valid >= bestValid * 0.7 && avg < bestAvgArea)
                    || (bestValid < 6 && valid > bestValid)) {
                best = f;
                bestAvgArea = avg;
                bestValid = valid;
            }
        }
        return best;
    }

    private static Field chooseStateField(Class<?> keyClass, List<Object> samples) {
        Field best = null;
        int bestHits = 0;
        for (Class<?> c = keyClass; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType() != String.class) continue;
                f.setAccessible(true);
                int hits = 0;
                for (Object sample : samples) {
                    try {
                        if (f.get(sample) instanceof String s && isKnownSkinState(s)) {
                            hits++;
                        }
                    } catch (Throwable ignored) {
                    }
                }
                if (hits > bestHits && hits >= Math.max(3, samples.size() / 4)) {
                    bestHits = hits;
                    best = f;
                }
            }
        }
        return best;
    }

    private static boolean isKnownSkinState(String s) {
        return "initial".equals(s) || "normal".equals(s) || "press".equals(s)
                || "disable".equals(s) || "select".equals(s)
                || "selected".equals(s) || "pressed".equals(s);
    }

    private static Field findKeyDataField(Class<?> keyClass) {
        for (Class<?> c = keyClass; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> t = f.getType();
                if (t.isPrimitive() || t.getName().startsWith("java.") || t.getName().startsWith("android.")) {
                    continue;
                }
                if (findNamedField(t, "id", String.class) != null
                        && (findNamedField(t, "type", Integer.class) != null
                        || findNamedField(t, "type", int.class) != null)) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        return null;
    }

    private static Field findNamedField(Class<?> cls, String name, Class<?> expectedType) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == expectedType) {
                    f.setAccessible(true);
                    return f;
                }
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }

    private static Field findFirstStringField(Class<?> cls) {
        Field id = findNamedField(cls, "id", String.class);
        if (id != null) return id;
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == String.class) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        return null;
    }

    private static Method findVisibleItemsMethod(Class<?> kbClass) {
        try {
            Method exact = kbClass.getMethod("getVisibleKeyLayoutItems");
            if (List.class.isAssignableFrom(exact.getReturnType())) return exact;
        } catch (NoSuchMethodException ignored) {
        }
        return null;
    }

    private static Method findActionButtonMethod(Class<?> kbClass, Class<?> keyClass) {
        try {
            Method exact = kbClass.getMethod("getActionButton");
            if (keyClass.isAssignableFrom(exact.getReturnType())) return exact;
        } catch (NoSuchMethodException ignored) {
        }
        for (Method m : kbClass.getMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 0
                    && keyClass.isAssignableFrom(m.getReturnType())) {
                return m;
            }
        }
        return null;
    }

    private static List<Method> findPaintSetters(Class<?> keyClass) {
        List<Method> privates = new ArrayList<>();
        List<Method> others = new ArrayList<>();
        for (Method m : keyClass.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.isSynthetic() || m.isBridge()) continue;
            if (m.getReturnType() != void.class || m.getParameterCount() != 1) continue;
            if (m.getParameterTypes()[0] != String.class) continue;
            m.setAccessible(true);
            if (Modifier.isPrivate(m.getModifiers())) privates.add(m);
            else others.add(m);
        }
        return !privates.isEmpty() ? privates : others;
    }
}
