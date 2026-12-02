package com.example.agent.asm;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

public class SafeClassWriter extends ClassWriter {
    
    private final ClassLoader loader;

    public SafeClassWriter(int flags, ClassLoader loader) {
        super(flags);
        this.loader = loader != null ? loader : ClassLoader.getSystemClassLoader();
    }

    @Override 
    protected String getCommonSuperClass(String a, String b) {
        try {
            if (isInterface(a) || isInterface(b)) return "java/lang/Object";
            Set<String> aChain = new HashSet<>();
            for (String c = a; c != null; c = superOf(c)) aChain.add(c);
            for (String c = b; c != null; c = superOf(c)) if (aChain.contains(c)) return c;
        } catch (IOException ignored) { }
            return "java/lang/Object";
    }

    private ClassReader read(String name) throws IOException {
        try (InputStream in = loader.getResourceAsStream(name + ".class")) {
            return in == null ? null : new ClassReader(in);
        }
    }

    private String superOf(String name) throws IOException {
        if (name.equals("java/lang/Object")) return null;
        ClassReader r = read(name);
        return r == null ? null : r.getSuperName();
    }

    private boolean isInterface(String name) throws IOException {
        ClassReader r = read(name);
        return r != null && (r.getAccess() & Opcodes.ACC_INTERFACE) != 0;
    }
}
