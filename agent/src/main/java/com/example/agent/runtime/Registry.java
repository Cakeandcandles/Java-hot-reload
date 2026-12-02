package com.example.agent.runtime;

import java.lang.invoke.MethodHandle;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class Registry {
    // Row = class id, column = method index. null = "no newer version, run the original"
    public static volatile MethodHandle[][] TABLE = new MethodHandle[0][];
    private static final Map<String, ClassInfo> BY_NAME = new ConcurrentHashMap<>();

    public static ClassInfo get(String internalName) {
        return BY_NAME.get(internalName);
    }

    public static synchronized ClassInfo register(ClassInfo classInfo) {
        classInfo.id = TABLE.length;
        MethodHandle[][] grown = Arrays.copyOf(TABLE, TABLE.length + 1);
        grown[classInfo.id] = new MethodHandle[classInfo.methodIndex.size()];
        TABLE = grown;
        BY_NAME.put(classInfo.name, classInfo);
        return classInfo;
    }

    // Never edit the table in place. always copy, change the copy, and assign it back
    public static synchronized void publish(int classId, MethodHandle[] newRow) {
        MethodHandle[][] copy = TABLE.clone();
        copy[classId] = newRow;
        TABLE = copy;
    }
}
