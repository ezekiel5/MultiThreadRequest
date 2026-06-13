package de.hainam.app.learn.springboot;

import java.util.*;

public class ChunkUtil {

    public static <T> List<List<T>> chunk(List<T> list, int size) {

        List<List<T>> result = new ArrayList<>();

        for (int i = 0; i < list.size(); i += size) {
            result.add(list.subList(i, Math.min(i + size, list.size())));
        }

        return result;
    }
}