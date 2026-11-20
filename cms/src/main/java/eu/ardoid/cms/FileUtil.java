/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package eu.ardoid.cms;


import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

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

    /** Overlay explicit publish includes after the normal filtered copy so they are copied verbatim. */
    public static void copyPublishingIncludes(Path indexXml, Path source, Path target) throws IOException {
        var factory=DocumentBuilderFactory.newInstance();
        try {
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
            var document=factory.newDocumentBuilder().parse(indexXml.toFile());
            Path sourceRoot=source.toRealPath(), outputRoot=target.toAbsolutePath().normalize();
            var children=document.getDocumentElement().getChildNodes();
            for(int i=0;i<children.getLength();i++) {
                var node=children.item(i);
                if(node.getNodeType()!=org.w3c.dom.Node.ELEMENT_NODE || !node.getNodeName().equals("publish")) continue;
                var includes=node.getChildNodes();
                for(int j=0;j<includes.getLength();j++) {
                    var include=includes.item(j);
                    if(include.getNodeType()!=org.w3c.dom.Node.ELEMENT_NODE || !include.getNodeName().equals("include")) continue;
                    String configured=include.getTextContent().trim();
                    if(configured.isEmpty() || configured.startsWith("/") || configured.contains("\\") || configured.matches("^[A-Za-z]:.*")) continue;
                    boolean directory=configured.endsWith("/");
                    String value=directory?configured.substring(0,configured.length()-1):configured;
                    Path relative=Path.of(value).normalize();
                    if(relative.isAbsolute() || relative.startsWith("..")) continue;
                    Path from=source.resolve(relative).normalize();
                    if(!from.startsWith(source) || !Files.exists(from,LinkOption.NOFOLLOW_LINKS) || !contained(from,sourceRoot)) continue;
                    if(directory) {
                        if(!Files.isDirectory(from,LinkOption.NOFOLLOW_LINKS)) continue;
                        try(var paths=Files.walk(from)) {
                            for(Path file:paths.sorted().toList()) {
                                if(Files.isSymbolicLink(file)) {
                                    if(!contained(file,sourceRoot)) throw new IOException("Explicit include symlink escapes source root: "+source.relativize(file));
                                    if(Files.isDirectory(file)) throw new IOException("Explicit include contains a directory symlink: "+source.relativize(file));
                                }
                                Path relativeFile=source.relativize(file);
                                if(Files.isDirectory(file,LinkOption.NOFOLLOW_LINKS)) createIncludedDirectory(relativeFile,outputRoot);
                                else if(Files.isRegularFile(file)) copyIncludedFile(relativeFile,file,outputRoot);
                            }
                        }
                    } else if(Files.isRegularFile(from)) copyIncludedFile(relative,from,outputRoot);
                }
            }
        } catch(IOException e) { throw e; }
        catch(Exception e) { throw new IOException("Could not read publishing includes from index.xml",e); }
    }

    private static boolean contained(Path path,Path realRoot) throws IOException {
        try { return path.toRealPath().startsWith(realRoot); }
        catch(IOException e) { return false; }
    }

    private static void copyIncludedFile(Path relative,Path from,Path outputRoot) throws IOException {
        Path to=outputRoot.resolve(relative).normalize();
        if(!to.startsWith(outputRoot)) throw new IOException("Explicit include escapes dest/: "+relative);
        Files.createDirectories(to.getParent());
        Files.copy(from,to,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.COPY_ATTRIBUTES);
    }

    private static void createIncludedDirectory(Path relative,Path outputRoot) throws IOException {
        Path to=outputRoot.resolve(relative).normalize();
        if(!to.startsWith(outputRoot)) throw new IOException("Explicit include escapes dest/: "+relative);
        Files.createDirectories(to);
    }
}
