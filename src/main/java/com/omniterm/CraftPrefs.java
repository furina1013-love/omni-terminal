package com.omniterm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

/**
 * 合成材料变种偏好（针对"可互相替换"的材料组，例如任意木板）：
 * - craftPreferences: 组 -> 优先使用的物品 id 顺序（排在前面的先用）；
 * - craftDisabled: 组 -> 禁止用于合成的物品 id。
 * 数据保存在 config/omni-terminal.json 中。
 */
final class CraftPrefs {
    private CraftPrefs() {}

    static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    static String groupKey(List<Holder<Item>> opts) {
        List<String> ids = new ArrayList<>();
        for (Holder<Item> h : opts) {
            String s = id(h.value());
            if (!ids.contains(s)) ids.add(s);
        }
        ids.sort(String::compareTo);
        return String.join(",", ids);
    }

    static boolean isDisabled(String groupKey, Item item) {
        List<String> dis = OmniConfig.get().craftDisabled.get(groupKey);
        return dis != null && dis.contains(id(item));
    }

    /** 所有变种（含已禁用的）按优先顺序排列：用户设置的优先项在前，其余保持默认顺序。 */
    static List<Holder<Item>> displayOrder(List<Holder<Item>> opts) {
        String key = groupKey(opts);
        List<String> pref = OmniConfig.get().craftPreferences.getOrDefault(key, List.of());
        List<Holder<Item>> out = new ArrayList<>();
        for (String pid : pref) {
            for (Holder<Item> h : opts) {
                if (id(h.value()).equals(pid)) {
                    boolean dup = false;
                    for (Holder<Item> o : out) {
                        if (o.value() == h.value()) {
                            dup = true;
                            break;
                        }
                    }
                    if (!dup) out.add(h);
                    break;
                }
            }
        }
        for (Holder<Item> h : opts) {
            boolean dup = false;
            for (Holder<Item> o : out) {
                if (o.value() == h.value()) {
                    dup = true;
                    break;
                }
            }
            if (!dup) out.add(h);
        }
        return out;
    }

    /** 实际合成时可用的变种：排除已禁用的，按优先顺序排列。 */
    static List<Holder<Item>> ordered(List<Holder<Item>> opts) {
        String key = groupKey(opts);
        List<Holder<Item>> out = new ArrayList<>();
        for (Holder<Item> h : displayOrder(opts)) {
            if (!isDisabled(key, h.value())) out.add(h);
        }
        return out;
    }

    static void toggleDisabled(List<Holder<Item>> opts, Item item) {
        String key = groupKey(opts);
        List<String> dis = new ArrayList<>(OmniConfig.get().craftDisabled.getOrDefault(key, List.of()));
        String pid = id(item);
        if (!dis.remove(pid)) dis.add(pid);
        if (dis.isEmpty()) OmniConfig.get().craftDisabled.remove(key);
        else OmniConfig.get().craftDisabled.put(key, dis);
        OmniConfig.save();
    }

    static void move(List<Holder<Item>> opts, Item item, int dir) {
        String key = groupKey(opts);
        List<Holder<Item>> order = displayOrder(opts);
        List<String> ids = new ArrayList<>();
        for (Holder<Item> h : order) ids.add(id(h.value()));
        int idx = ids.indexOf(id(item));
        int j = idx + dir;
        if (idx < 0 || j < 0 || j >= ids.size()) return;
        String tmp = ids.get(idx);
        ids.set(idx, ids.get(j));
        ids.set(j, tmp);
        OmniConfig.get().craftPreferences.put(key, ids);
        OmniConfig.save();
    }

    static void reset(List<Holder<Item>> opts) {
        String key = groupKey(opts);
        OmniConfig.get().craftPreferences.remove(key);
        OmniConfig.get().craftDisabled.remove(key);
        OmniConfig.save();
    }
}
