package com.example.agent;

import java.lang.instrument.ClassDefinition;
import java.lang.instrument.Instrumentation;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.Map;
import java.io.File;
import java.io.IOException;

public class MainAgent {

    public static void premain(String args, Instrumentation inst) throws Exception {
        System.out.println("Agent loaded");

        WatchService watchService = FileSystems.getDefault().newWatchService();

        Path root = Paths.get(args != null ? args : "/Users/cakeandcandles/OSS/hot-reload/demo/target/classes");

        Map<WatchKey, Path> directories = new HashMap<>();

        Files.walkFileTree(root, new SimpleFileVisitor <Path>() {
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

        Thread t = new Thread(() -> {
            try {
                while (true) {
                    WatchKey key = watchService.take();
                    Path directory = directories.get(key);

                    for (WatchEvent<?> event : key.pollEvents()) {
                        if (event.kind() == StandardWatchEventKinds.OVERFLOW) continue;
                        System.out.println(event.kind().name() + ": " + event.context());

                        Path changedFile = directory.resolve((Path) event.context());
                        System.out.println("This is what changed: " + changedFile);
                        byte[] fileBytes = readFileBytes(changedFile);

                        if (fileBytes.length == 1) { // Something went wrong and error is already logged
                            break;
                        }
                        try {
                            redefineClass(changedFile, root, inst);
                        } catch (Exception e) {
                            // TODO: handle exception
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

        System.out.println("Watching directory: " + root);
    }

    private static byte[] readFileBytes(Path path) {
        try {
            return Files.readAllBytes(path);
        } catch (Exception e) {
            System.out.println("Something went wrong while reading the bytes: " + e.getMessage());
        }
        return new byte[1];
    }

    // private static String getFullyQualifiedClassName(Path file, Path root) {
    //     Path relative = root.relativize(file);
    //     return relative.toString().replace(File.separatorChar, '.').replaceAll("\\.class$", "");
    // }

    private static void redefineClass(Path changedFile, Path root, Instrumentation inst) throws Exception {
        String className = root.relativize(changedFile)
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
}
