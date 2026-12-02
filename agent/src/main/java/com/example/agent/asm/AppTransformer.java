package com.example.agent.asm;

import java.io.ObjectInputFilter.Config;
import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

import com.example.agent.runtime.ClassInfo;
import com.example.agent.runtime.Registry;

// Runs on every class right before it loads
public class AppTransformer implements ClassFileTransformer {
    @Override 
    public byte[] transform(ClassLoader classLoader, String className, Class<?> beingRedefined, ProtectionDomain pd, byte[] bytes) {
        try {
            if (classLoader == null || className == null) return null; // JDK classes
            if (!className.startsWith(Config.APP_PREFIX)) return null; // Not the app
            if (className.contains("$$hr")) return null; // Our generated classes. It is possible that a user would name a class like this, but not likely

            ClassReader cr = new ClassReader(bytes);
            if ((cr.getAccess() & (Opcodes.ACC_INTERFACE | Opcodes.ACC_ANNOTATION)) != 0) return null;

            ClassInfo classInfo = Registry.get(className);
            if (classInfo == null) {
                classInfo = Registry.register(ShapeReader.read(cr, classLoader)); // First load only
                // during a redefine, REUSE the existing info so the ids and indexes stay identical
            }

            ClassWriter cw = new SafeClassWriter(ClassWriter.COMPUTE_FRAMES, classLoader);
            cr.accept(new AppClassVisitor(cw, classInfo), ClassReader.SKIP_FRAMES);
            byte[] out = cw.toByteArray();
            // Debug.dump(className, out);
            return out;
        } catch (Throwable t) {
            t.printStackTrace(); // We need this- the JVM would silently swallow exceptions thrown here
            return null; // null = "Leave this class unchanged"
        }
    }
}
