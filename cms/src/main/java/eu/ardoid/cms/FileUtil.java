/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package eu.ardoid.cms;


import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Set;

public class FileUtil {

    public static void deleteDirectory(Path directory) throws IOException {

        if (!Files.exists(directory)) {
            return;
        }

        Files.walkFileTree(directory, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file); // Dateien löschen
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                Files.delete(dir); // Ordner löschen, wenn er leer ist
                return FileVisitResult.CONTINUE;
            }
        });
    }
    
    public static void copyDirectory(Path source, Path target) throws IOException {
        // Auszuschließende Verzeichnisse
        Set<String> excludedDirs = Set.of("node_modules");

        // Auszuschließende Dateiendungen
        Set<String> excludedExtensions = Set.of(".zip");

        // Zielverzeichnis anlegen
        if (!Files.exists(target)) {
            Files.createDirectories(target);
        }

        Files.walkFileTree(source, new SimpleFileVisitor<Path>() {

            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                String dirName = dir.getFileName().toString();
                if (excludedDirs.contains(dirName)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }

                Path relative = source.relativize(dir);
                Path targetDir = target.resolve(relative);

                if (!Files.exists(targetDir)) {
                    Files.createDirectories(targetDir);
                }

                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                String fileName = file.getFileName().toString().toLowerCase();

                for (String extension : excludedExtensions) {
                    if (fileName.endsWith(extension)) {
                        return FileVisitResult.CONTINUE;
                    }
                }
                Path relative = source.relativize(file);
                Path targetFile = target.resolve(relative);

                Files.copy(file, targetFile, StandardCopyOption.REPLACE_EXISTING);

                return FileVisitResult.CONTINUE;
            }
        });
    }
}