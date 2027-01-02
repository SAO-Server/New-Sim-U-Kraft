package com.xiaoliang.simukraft.client;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class CityNameCache {
    private static final Map<UUID, String> cityNames = new ConcurrentHashMap<>();

    public static void put(UUID cityId, String cityName) {
        if (cityId == null) {
            return;
        }
        if (cityName == null) {
            cityNames.remove(cityId);
            return;
        }
        cityNames.put(cityId, cityName);
    }

    public static String get(UUID cityId) {
        return cityId != null ? cityNames.get(cityId) : null;
    }

    public static boolean contains(UUID cityId) {
        return cityId != null && cityNames.containsKey(cityId);
    }

    public static void clear() {
        cityNames.clear();
    }
}