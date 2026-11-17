package eu.ardoid.cms;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Builds and validates an isolated selective output before promoting it over dest/. */
public final class SelectivePublisher {
    private SelectivePublisher() {}

    public record Result(Path reportPath, boolean promoted, int fullFiles, long fullBytes,
            int selectedFiles, long selectedBytes, int omittedFiles, long omittedBytes,
            List<String> blockers) {
        public Result { blockers=List.copyOf(blockers); }
    }

    private record Totals(int count,long bytes,Map<String,long[]> categories,Set<String> paths) {}

    public static Result execute(Path indexXml,Path fullOutput,Path sharedPageDir,
            PublishingAnalysis.AnalysisResult analysis,PublishingAnalysis.Options options) throws IOException {
        Path full=fullOutput.toAbsolutePath().normalize();
        Path parent=full.getParent();
        Path report=PublishingAnalysis.buildDirectory(indexXml,full).resolve("selective-report.json");
        List<String> blockers=new ArrayList<>();
        List<String> uncertainties=analysis.uncertainDependencies();
        blockers.addAll(prefix("Missing dependency",analysis.missingReferences()));
        blockers.addAll(prefix("Invalid publishing include",analysis.invalidIncludes()));
        if(!uncertainties.isEmpty() && !options.reviewUncertain())
            blockers.addAll(prefix("Unreviewed uncertain dependency",uncertainties));

        Totals fullTotals=measure(full);
        Path candidate=Files.createTempDirectory(parent,".dest-selective-candidate-");
        Totals selectedTotals=new Totals(0,0,new TreeMap<>(),Set.of());
        Path backup=null;
        boolean destinationReplaced=false;
        try {
            copyDirectoryPermissions(full,candidate);
            copyRequiredFiles(full,candidate,analysis.requiredFiles(),blockers);
            selectedTotals=measure(candidate);
            compareRequiredBytes(full,candidate,analysis.requiredFiles(),blockers);

            PublishingAnalysis.AnalysisResult candidateAnalysis=PublishingAnalysis.inspect(indexXml,candidate,sharedPageDir);
            blockers.addAll(prefix("Candidate missing dependency",candidateAnalysis.missingReferences()));
            blockers.addAll(prefix("Candidate invalid include",candidateAnalysis.invalidIncludes()));
            if(!candidateAnalysis.uncertainDependencies().isEmpty() && !options.reviewUncertain())
                blockers.addAll(prefix("Candidate has unreviewed uncertainty",candidateAnalysis.uncertainDependencies()));
            if(!new TreeSet<>(analysis.requiredFiles()).containsAll(candidateAnalysis.requiredFiles()))
                blockers.add("Candidate analysis found dependencies outside the selected publication manifest");
            if(!selectedTotals.paths().equals(new TreeSet<>(analysis.requiredFiles()))) {
                TreeSet<String> absent=new TreeSet<>(analysis.requiredFiles()); absent.removeAll(selectedTotals.paths());
                TreeSet<String> extra=new TreeSet<>(selectedTotals.paths()); extra.removeAll(analysis.requiredFiles());
                if(!absent.isEmpty()) blockers.add("Required files absent from candidate: "+String.join(", ",absent));
                if(!extra.isEmpty()) blockers.add("Unexpected files in candidate: "+String.join(", ",extra));
            }
            blockers=blockers.stream().distinct().sorted().toList();
            Set<String> omitted=new TreeSet<>(fullTotals.paths()); omitted.removeAll(selectedTotals.paths());
            long omittedBytes=omitted.stream().mapToLong(p->size(full.resolve(p))).sum();
            String status=blockers.isEmpty()?"validated":"blocked";
            writeReport(report,status,fullTotals,selectedTotals,omitted,omittedBytes,uncertainties,options.reviewUncertain(),blockers,false,full);
            if(blockers.isEmpty()) {
                backup=replaceDestination(full,candidate,parent);
                destinationReplaced=true;
                writeReport(report,"validated",fullTotals,selectedTotals,omitted,omittedBytes,uncertainties,options.reviewUncertain(),List.of(),true,full);
                try { FileUtil.deleteDirectory(backup); backup=null; }
                catch(IOException cleanup) {
                    System.out.println("WARNING: Validated selective output is active; temporary full-copy backup cleanup failed at "+backup.getFileName()+".");
                    backup=null;
                }
                print(fullTotals,selectedTotals,omitted.size(),omittedBytes,uncertainties,options.reviewUncertain(),List.of(),report);
                return new Result(report,true,fullTotals.count(),fullTotals.bytes(),selectedTotals.count(),selectedTotals.bytes(),omitted.size(),omittedBytes,List.of());
            }
            print(fullTotals,selectedTotals,omitted.size(),omittedBytes,uncertainties,options.reviewUncertain(),blockers,report);
            return new Result(report,false,fullTotals.count(),fullTotals.bytes(),selectedTotals.count(),selectedTotals.bytes(),omitted.size(),omittedBytes,blockers);
        } catch(IOException|RuntimeException e) {
            if(destinationReplaced && backup!=null) {
                try {
                    if(Files.exists(full,LinkOption.NOFOLLOW_LINKS)) FileUtil.deleteDirectory(full);
                    move(backup,full); backup=null;
                } catch(IOException restore) {
                    e.addSuppressed(restore);
                    blockers.add("Rollback failed; the full-copy backup is retained at "+backup.getFileName()+": "+restore.getMessage());
                }
            }
            blockers.add("Selective candidate validation failed: "+e.getMessage());
            blockers=blockers.stream().distinct().sorted().toList();
            Set<String> omitted=fullTotals.paths();
            try { writeReport(report,"failed",fullTotals,selectedTotals,omitted,fullTotals.bytes(),uncertainties,options.reviewUncertain(),blockers,false,full); }
            catch(IOException reportError) { e.addSuppressed(reportError); }
            print(fullTotals,selectedTotals,omitted.size(),fullTotals.bytes(),uncertainties,options.reviewUncertain(),blockers,report);
            return new Result(report,false,fullTotals.count(),fullTotals.bytes(),selectedTotals.count(),selectedTotals.bytes(),omitted.size(),fullTotals.bytes(),blockers);
        } finally {
            if(Files.exists(candidate,LinkOption.NOFOLLOW_LINKS)) FileUtil.deleteDirectory(candidate);
        }
    }

    private static List<String> prefix(String label,List<String> values) {
        return values.stream().map(value->label+": "+value).toList();
    }

    private static void copyRequiredFiles(Path full,Path candidate,List<String> required,List<String> blockers) throws IOException {
        Path fullReal=full.toRealPath();
        for(String value:new TreeSet<>(required)) {
            Path relative=Path.of(value).normalize();
            if(relative.isAbsolute() || relative.startsWith("..")) { blockers.add("Unsafe selected path: "+value); continue; }
            Path from=full.resolve(relative).normalize();
            if(!from.startsWith(full)) { blockers.add("Selected path escapes dest/: "+value); continue; }
            if(!Files.exists(from,LinkOption.NOFOLLOW_LINKS)) { blockers.add("Required output is missing: "+value); continue; }
            Path real=from.toRealPath();
            if(!real.startsWith(fullReal)) { blockers.add("Required output escapes dest/ through a symlink: "+value); continue; }
            if(!Files.isRegularFile(real)) { blockers.add("Required output is not a regular file: "+value); continue; }
            Path to=candidate.resolve(relative).normalize();
            if(!to.startsWith(candidate)) { blockers.add("Selected path escapes candidate directory: "+value); continue; }
            createCandidateDirectories(full,candidate,to.getParent());
            Files.copy(real,to,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.COPY_ATTRIBUTES);
        }
    }

    private static void createCandidateDirectories(Path full,Path candidate,Path target) throws IOException {
        Path relative=candidate.relativize(target), current=candidate;
        for(Path part:relative) {
            current=current.resolve(part);
            if(!Files.exists(current,LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(current);
            Path sourceDirectory=full.resolve(candidate.relativize(current));
            if(Files.isDirectory(sourceDirectory,LinkOption.NOFOLLOW_LINKS)) copyDirectoryPermissions(sourceDirectory,current);
            else setSafeDirectoryPermissions(current);
        }
    }

    /** Temp roots default to private mode; copy the generated tree's intended access instead. */
    private static void copyDirectoryPermissions(Path source,Path target) throws IOException {
        try { Files.setPosixFilePermissions(target,Files.getPosixFilePermissions(source)); }
        catch(UnsupportedOperationException ignored) { /* This filesystem does not expose POSIX modes. */ }
    }

    /** New publication directories need traversal/read access without granting write access. */
    private static void setSafeDirectoryPermissions(Path directory) throws IOException {
        try {
            Files.setPosixFilePermissions(directory,EnumSet.of(PosixFilePermission.OWNER_READ,PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE,PosixFilePermission.GROUP_READ,PosixFilePermission.GROUP_EXECUTE,
                    PosixFilePermission.OTHERS_READ,PosixFilePermission.OTHERS_EXECUTE));
        } catch(UnsupportedOperationException ignored) { /* Keep the platform's normal directory defaults. */ }
    }

    private static void compareRequiredBytes(Path full,Path candidate,List<String> required,List<String> blockers) throws IOException {
        for(String value:new TreeSet<>(required)) {
            Path original=full.resolve(value).normalize(), staged=candidate.resolve(value).normalize();
            if(Files.isRegularFile(original) && Files.isRegularFile(staged) && Files.mismatch(original,staged)!=-1)
                blockers.add("Candidate content differs from full-copy output: "+value);
        }
    }

    private static Totals measure(Path root) throws IOException {
        Path realRoot=root.toRealPath();
        TreeMap<String,long[]> categories=new TreeMap<>();
        TreeSet<String> paths=new TreeSet<>(); long bytes=0;
        try(var stream=Files.walk(root)) {
            for(Path file:stream.sorted().toList()) {
                if(Files.isSymbolicLink(file)) {
                    Path real=file.toRealPath();
                    if(!real.startsWith(realRoot)) throw new IOException("Output symlink escapes its root: "+root.relativize(file));
                }
                if(!Files.isRegularFile(file)) continue;
                Path real=file.toRealPath();
                if(!real.startsWith(realRoot)) throw new IOException("Output file escapes its root: "+root.relativize(file));
                String relative=root.relativize(file).toString().replace('\\','/');
                long size=Files.size(real); bytes+=size; paths.add(relative);
                String category=category(file.getFileName().toString());
                long[] values=categories.computeIfAbsent(category,k->new long[2]); values[0]++; values[1]+=size;
            }
        }
        return new Totals(paths.size(),bytes,categories,paths);
    }

    private static String category(String fileName) {
        int dot=fileName.lastIndexOf('.');
        return dot<=0?"(no extension)":fileName.substring(dot).toLowerCase(java.util.Locale.ROOT);
    }
    private static long size(Path path) {
        try { return Files.size(path); } catch(IOException e) { return 0; }
    }

    private static Path replaceDestination(Path full,Path candidate,Path parent) throws IOException {
        Path backup=Files.createTempDirectory(parent,".dest-full-copy-backup-");
        FileUtil.deleteDirectory(backup);
        boolean backedUp=false;
        try {
            move(full,backup); backedUp=true;
            move(candidate,full);
        } catch(IOException failure) {
            if(backedUp && !Files.exists(full,LinkOption.NOFOLLOW_LINKS)) {
                try { move(backup,full); backedUp=false; }
                catch(IOException restore) { failure.addSuppressed(restore); }
            }
            throw failure;
        }
        return backup;
    }

    private static void move(Path from,Path to) throws IOException {
        try { Files.move(from,to,StandardCopyOption.ATOMIC_MOVE); }
        catch(AtomicMoveNotSupportedException e) { Files.move(from,to); }
    }

    private static void writeReport(Path report,String status,Totals full,Totals selected,Set<String> omitted,
            long omittedBytes,List<String> uncertainties,boolean reviewAcknowledged,List<String> blockers,
            boolean promoted,Path fullRoot) throws IOException {
        StringBuilder b=new StringBuilder("{\n  \"schemaVersion\": 1,\n  \"status\": \"").append(status)
                .append("\",\n  \"promoted\": ").append(promoted)
                .append(",\n  \"reviewUncertainAcknowledged\": ").append(reviewAcknowledged)
                .append(",\n  \"fullCopy\": {\"fileCount\": ").append(full.count()).append(", \"totalBytes\": ").append(full.bytes()).append("},\n")
                .append("  \"selectiveOutput\": {\"fileCount\": ").append(selected.count()).append(", \"totalBytes\": ").append(selected.bytes()).append("},\n")
                .append("  \"omitted\": {\"fileCount\": ").append(omitted.size()).append(", \"totalBytes\": ").append(omittedBytes).append(", \"categories\": [");
        TreeMap<String,long[]> omittedCategories=new TreeMap<>();
        for(String path:omitted) {
            String ext=category(Path.of(path).getFileName().toString());
            long[] values=omittedCategories.computeIfAbsent(ext,k->new long[2]);
            values[0]++; values[1]+=size(fullRoot.resolve(path));
        }
        int i=0;
        for(var entry:omittedCategories.entrySet()) {
            if(i++>0)b.append(',');
            b.append("{\"extension\":\"").append(escape(entry.getKey())).append("\",\"fileCount\":").append(entry.getValue()[0]).append(",\"totalBytes\":").append(entry.getValue()[1]).append("}");
        }
        b.append("]},\n  \"uncertainDependencies\": ").append(stringArray(uncertainties))
                .append(",\n  \"blockingReasons\": ").append(stringArray(blockers)).append("\n}\n");
        Files.writeString(report,b.toString(),StandardCharsets.UTF_8);
    }

    private static String stringArray(List<String> values) {
        StringBuilder b=new StringBuilder("[");
        for(int i=0;i<values.size();i++) { if(i>0)b.append(','); b.append('"').append(escape(values.get(i))).append('"'); }
        return b.append(']').toString();
    }
    private static String escape(String value) { return value.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","\\r").replace("\t","\\t"); }

    private static void print(Totals full,Totals selected,int omitted,long omittedBytes,List<String> uncertainties,
            boolean acknowledged,List<String> blockers,Path report) {
        System.out.println("=== SelectivePublishing ===");
        System.out.println("Full-copy output: "+full.count()+" files, "+full.bytes()+" bytes");
        System.out.println("Selective candidate: "+selected.count()+" files, "+selected.bytes()+" bytes");
        System.out.println("Omitted candidates: "+omitted+" files, "+omittedBytes+" bytes");
        System.out.println("Uncertain dependencies: "+uncertainties.size());
        if(!uncertainties.isEmpty() && acknowledged) System.out.println("WARNING: Uncertain dependencies explicitly acknowledged by <publish reviewUncertain=\"true\">.");
        for(String blocker:consoleBlockers(blockers)) System.out.println("ERROR: Selective publishing blocked: "+blocker);
        System.out.println("SelectivePublishing => build/selective-report.json");
        System.out.println();
    }

    /** Candidate validation can repeat a finding already reported for the full output. */
    private static List<String> consoleBlockers(List<String> blockers) {
        Map<String,String> unique=new TreeMap<>();
        for(String blocker:blockers) {
            int separator=blocker.indexOf(": ");
            String finding=separator<0?blocker:blocker.substring(separator+2);
            unique.putIfAbsent(finding,blocker);
        }
        return List.copyOf(unique.values());
    }
}
