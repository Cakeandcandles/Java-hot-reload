package com.example.agent.runtime;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MutableCallSite;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// Everything the agent knows about the one app class
// Created once by ShapeReader and never replaced
public final class ClassInfo {

    // Row number in Registry.TABLE. Assigned by Registry.register()
    public int id = -1;

    // Internal name
    public final String name;

    // The class loader that laoded the original class
    public final ClassLoader classLoader;

    /**
     * Original shape of the class:
     */

    // Superclass internal name
    public final String superName;

    // Interface internal names (empty array if there are none)
    public final String[] interfaces;

    // Access flags of the class (used to detect: 'was a class, now an enum', etc.)
    public final int access;

    // Slot number in this class's TABLE row
    // Only for normal methods and constructors
    public final Map<String, Integer> methodIndex;

    // Every method and field of the original class, including lambdas. 
    // Used to compare shapes of old and new code
    public final Set<String> originalMembers;

    // nameDesc of every method that was originally static
    public final Set<String> originalStaticMethods;

    /**
     * Reload state. Changes on every slow-path reload
     */

    // How many version classes have been made. The next one is name + "$$hr" + (versionCount + 1)
    public int versionCount = 0;

    // True once any version class exists. After that, every reload takes the slow path
    public volatile boolean hasVersion = false;

    // nameDesc -> handle to that method in the NEWEST version class (all methods, including new ones)
    public final Map<String, MethodHandle> newestHandles = new ConcurrentHashMap<>();

    // nameDesc -> invokedynamic call sites that call this new method. Weak so unused ones can be garbage-collected
    public final Map<String, List<WeakReference<MutableCallSite>>> callSites = new ConcurrentHashMap<>();

    // Lazily cached objects

    private volatile Class<?> originalClass;
    private volatile MethodHandles.Lookup lookupKey;

    public ClassInfo(String name, ClassLoader classLoader, String superName, String[] interfaces,
                int access, Map<String, Integer> methodIndex, Set<String> originalMembers, Set<String> originalStaticMethods)
    {
        this.name = name;
        this.classLoader = classLoader;
        this.superName = superName;
        this.interfaces = interfaces == null ? new String[0] : interfaces;
        this.access = access;
        this.methodIndex = Map.copyOf(methodIndex); // Read only from now on
        this.originalMembers = Set.copyOf(originalMembers);
        this.originalStaticMethods = Set.copyOf(originalStaticMethods);
    }

    // One standard format for member keys, so the comparisons always match
    public static String memberKey(String name, String desc, boolean isStatic) {
        return name + desc + (isStatic ? ":S" : "");
    }

    // The loaded original Class object. Only call this AFTER the class has loaded (i.e during reloads)
    public Class<?> originalClass() throws ClassNotFoundException {
        Class<?> c = originalClass;
        if (c == null) {
            c = Class.forName(name.replace('/', '.'), false, classLoader);
            originalClass = c;
        }
        return c;
    }

    // Greeter's own full-access Lookup, obtained through the injected __hr$lookup() method
    public MethodHandles.Lookup lookupKey() throws ReflectiveOperationException {
        MethodHandles.Lookup k = lookupKey;
        if (k == null) {
            Method m = originalClass().getDeclaredMethod("__hr$lookup");
            m.setAccessible(true);
            k = (MethodHandles.Lookup) m.invoke(null);
            lookupKey = k;
        }
        return k;
    }

    public boolean isStaticInOriginal(String nameDesc) {
        return originalStaticMethods.contains(nameDesc);
    }

    @Override 
    public String toString() {
        return "ClassInfo[" + id + " " + name + " v" + versionCount + "]";
    }
}
