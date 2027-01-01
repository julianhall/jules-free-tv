package com.julesfreetv.player.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** All items of one kind (live, movies or series), grouped by category in playlist order. */
public final class Catalog {
    public final List<Item> items = new ArrayList<>();
    public final Map<String, List<Item>> byCategory = new LinkedHashMap<>();
    private Map<String, Item> byKey;

    public void add(Item i) {
        if (i.category == null || i.category.isEmpty()) i.category = "Other";
        items.add(i);
        List<Item> l = byCategory.get(i.category);
        if (l == null) byCategory.put(i.category, l = new ArrayList<>());
        l.add(i);
        byKey = null;
    }

    public List<String> categories() { return new ArrayList<>(byCategory.keySet()); }

    public List<Item> in(String category) {
        List<Item> l = byCategory.get(category);
        return l == null ? Collections.<Item>emptyList() : l;
    }

    public synchronized Item find(String key) {
        if (byKey == null) {
            byKey = new HashMap<>();
            for (Item i : items) byKey.put(i.key(), i);
        }
        return byKey.get(key);
    }

    public List<Item> pick(List<String> keys) {
        List<Item> out = new ArrayList<>();
        for (String k : keys) { Item i = find(k); if (i != null) out.add(i); }
        return out;
    }
}
