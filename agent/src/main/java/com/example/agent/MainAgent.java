package com.example.agent;

import java.lang.instrument.ClassDefinition;
import java.lang.instrument.Instrumentation;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import com.example.agent.asm.AppTransformer;

import java.io.File;
import java.io.IOException;


// NOTE: When source code is changed, VS Code automatically compiles it to the .class file, essentially removing a step of the process: watching the source code and recompiling it on change
// We still need to support this though
public class MainAgent {

    private static final Path CLASSPATH = Paths.get("/Users/cakeandcandles/OSS/hot-reload/demo/target/classes");

    public static void premain(String args, Instrumentation inst) throws Exception {
        System.out.println("Agent loaded successfully");
        
        inst.addTransformer(new AppTransformer(), true);

        WatchService watchService = FileSystems.getDefault().newWatchService();

        Map<WatchKey, Path> classDirectories = new HashMap<>();

        Files.walkFileTree(CLASSPATH, new SimpleFileVisitor <Path>() {
            @Override 
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attr) throws IOException {
                WatchKey key = dir.register(
                    watchService,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY,
                    StandardWatchEventKinds.ENTRY_DELETE);

                classDirectories.put(key, dir);

                System.out.println("Watching: " + dir);
                return FileVisitResult.CONTINUE;
            }
        });

        Thread t = new Thread(() -> {
            try {
                while (true) {
                    WatchKey key = watchService.take();
                    Path directory = classDirectories.get(key);

                    for (WatchEvent<?> event : key.pollEvents()) {
                        if (event.kind() == StandardWatchEventKinds.OVERFLOW) continue;
                        System.out.println(event.kind().name() + ": " + event.context());

                        Path changedFile = directory.resolve((Path) event.context());
                        System.out.println("This is what changed (.class): " + changedFile);
                        byte[] fileBytes = readFileBytes(changedFile);

                        if (fileBytes.length == 1) { // Something went wrong and error is already logged
                            break;
                        }
                        try {
                            redefineClass(changedFile, inst);
                        } catch (Exception e) {
                            System.out.println("Something went wrong: " + e.getMessage());
                        }
                    }
                    if (!key.reset()) break;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "hot-reload-watcher");
        t.setDaemon(true);
        t.start();

        Thread t2 = new Thread(() -> {
            try {
                watchSourceCode(CLASSPATH);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception ex) {
                System.out.println("Error watching the source code: " + ex.getMessage());
            }
        }, "hot-reload-source-code-watcher");
        t2.setDaemon(true);
        t2.start();

        System.out.println("Watching directory: " + CLASSPATH);
    }

    private static byte[] readFileBytes(Path path) {
        try {
            return Files.readAllBytes(path);
        } catch (Exception e) {
            System.out.println("Something went wrong while reading the bytes: " + e.getMessage());
        }
        return new byte[1];
    }


    private static void redefineClass(Path changedFile, Instrumentation inst) throws Exception {
        String className = CLASSPATH.relativize(changedFile)
            .toString()
            .replace(File.separatorChar, '.');

        className = className.substring(0, className.length() - 6);

        Class<?> targetClass = null;
        for (Class<?> clazz : inst.getAllLoadedClasses()) {
            if (clazz.getName().equals(className)) {
                targetClass = clazz;
                break;
            }
        }

        if (targetClass == null) {
            System.out.println("Class not loaded: " + className);
            return;
        }

        if (!inst.isModifiableClass(targetClass)) {
            System.out.println("Class cannot be modified: " + className);
            return;
        }

        byte[] bytecode = Files.readAllBytes(changedFile);
        inst.redefineClasses(new ClassDefinition(targetClass, bytecode));
        System.out.println("Redifined: " + className);
    }

    // This method is gonna be called inside the second thread.
    // one idea is that when it detects a change was made, it automatically Thread.sleeps for a short time so that we don't pick up every single thing
    // or somehow if we are able to wait until the user is done typing, like when there is a change we wake up, and when changes cease we update the byte code
    private static void watchSourceCode(Path classPath) throws Exception {
        WatchService watchService = FileSystems.getDefault().newWatchService();

        Path sourceCodeRoot = Paths.get("/Users/cakeandcandles/OSS/hot-reload/demo/src/main/java/com/example/demo");
        Map<WatchKey, Path> directories = new HashMap<>();

        Files.walkFileTree(sourceCodeRoot, new SimpleFileVisitor <Path>() {
            @Override 
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attr) throws IOException {
                WatchKey key = dir.register(
                    watchService,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY,
                    StandardWatchEventKinds.ENTRY_DELETE);

                directories.put(key, dir);

                System.out.println("Watching: " + dir);
                return FileVisitResult.CONTINUE;
            }
        });

        while (true) {
            WatchKey key = watchService.take();
            Path directory = directories.get(key);

            for (WatchEvent<?> event : key.pollEvents()) {
                if (event.kind() == StandardWatchEventKinds.OVERFLOW) continue;
                System.out.println(event.kind().name() + ": " + event.context());

                Path changedFile = directory.resolve((Path) event.context());
                System.out.println("This is what changed: " + changedFile);

                // Thread.sleep(10000); // Sleep for 10 seconds so changes can actually be typed without the program going nuts
                byte[] fileBytes = readFileBytes(changedFile);
                if (fileBytes.length == 1) break;

                compileChangedSourceCode(changedFile, CLASSPATH);
            }
            if (!key.reset()) break;
        }
    }

    private static void compileChangedSourceCode(Path sourceFile, Path outputDir) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();

        if (compiler == null) {
            throw new IllegalStateException("Compiler not found. Make sure you are using a JDK and not a JRE");
        }

        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try {
            Files.createDirectories(outputDir);

            try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(diagnostics, null, null)) {
                Iterable<? extends JavaFileObject> compilationUnits = 
                    fileManager.getJavaFileObjectsFromFiles(Collections.singletonList(sourceFile.toFile()));

                String classpath = System.getProperty("java.class.path") + File.pathSeparator + outputDir.toString();
                
                List<String> options = List.of("-d", CLASSPATH.toString(), "-classpath", classpath);

                JavaCompiler.CompilationTask task = compiler.getTask(
                    null,
                    fileManager,
                    diagnostics,
                    options,
                    null,
                    compilationUnits
                );

                if (task.call()) {
                    System.out.println("Successfully compiled to: " + CLASSPATH.toAbsolutePath());
                } else {
                    for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics.getDiagnostics()) {
                        System.err.printf("Line %d: %s%n",
                                diagnostic.getLineNumber(),
                                diagnostic.getMessage(null));
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
