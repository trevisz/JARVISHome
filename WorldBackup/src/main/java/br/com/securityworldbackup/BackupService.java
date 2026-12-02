package br.com.securityworldbackup;

import br.com.securityworldbackup.network.BackupStateMessage;
import br.com.securityworldbackup.network.WorldBackupNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class BackupService {
    private static final ConcurrentLinkedQueue<Result> RESULTS = new ConcurrentLinkedQueue<Result>();
    private static volatile boolean running;
    private static volatile String status = "";

    private BackupService() { }

    public static boolean isRunning() { return running; }
    public static String status() { return status; }

    public static void start(final MinecraftServer server, BackupStateData data) {
        if (running) return;
        final WorldServer world = BackupStateData.primaryWorld(server);
        if (world == null) return;
        final File source = world.getSaveHandler().getWorldDirectory();
        final File parent = source.getParentFile() == null ? source : source.getParentFile();
        final File backupDirectory = new File(parent, source.getName() + "_backups");
        final String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss-SSS", Locale.ROOT).format(new Date());
        final File staging = new File(backupDirectory, ".snapshot-" + stamp);
        if (!backupDirectory.exists() && !backupDirectory.mkdirs()) {
            finish(server, data, false, "Não foi possível criar a pasta de backup: " + backupDirectory.getAbsolutePath());
            return;
        }

        running = true;
        status = "Preparando cópia do mundo";
        WorldBackupEvents.broadcastChat(server, "§e[Backup] Iniciando backup do mundo " + source.getName() + ".");
        publish(server, data);
        try {
            server.getCommandManager().executeCommand(server, "save-all");
            server.getCommandManager().executeCommand(server, "save-off");
        } catch (Throwable error) {
            try { server.getCommandManager().executeCommand(server, "save-on"); } catch (Throwable ignored) { }
            finish(server, data, false, "Falha ao salvar o mundo antes da cópia: " + reason(error));
            return;
        }

        Thread copyThread = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    copyDirectory(source, staging);
                    RESULTS.add(Result.copyReady(staging, backupDirectory, source.getName(), stamp));
                } catch (Throwable error) {
                    deleteRecursively(staging);
                    RESULTS.add(Result.failure("Falha ao copiar o mundo: " + reason(error), true));
                }
            }
        }, "WorldBackup-Snapshot");
        copyThread.setDaemon(true);
        try { copyThread.start(); }
        catch (Throwable error) {
            try { server.getCommandManager().executeCommand(server, "save-on"); } catch (Throwable ignored) { }
            deleteRecursively(staging);
            finish(server, data, false, "Falha ao iniciar cópia do mundo: " + reason(error));
        }
    }

    public static void processResults(final MinecraftServer server, BackupStateData data) {
        Result result;
        while ((result = RESULTS.poll()) != null) {
            if (result.snapshotReady) {
                try {
                    server.getCommandManager().executeCommand(server, "save-on");
                } catch (Throwable error) {
                    deleteRecursively(result.staging);
                    finish(server, data, false, "Falha ao reativar o salvamento: " + reason(error));
                    continue;
                }
                status = "Compactando backup";
                publish(server, data);
                startArchiveWorker(result);
            } else {
                if (result.mustReenableSaving) {
                    try { server.getCommandManager().executeCommand(server, "save-on"); } catch (Throwable ignored) { }
                }
                finish(server, data, result.success, result.message, result.warning);
            }
        }
    }

    private static void startArchiveWorker(final Result copy) {
        Thread archiveThread = new Thread(new Runnable() {
            @Override public void run() {
                File temporary = null;
                try {
                    File rar = findWinRar();
                    String extension = rar == null ? ".zip" : ".rar";
                    String baseName = copy.worldName + "_" + copy.stamp;
                    File target = new File(copy.backupDirectory, baseName + extension);
                    temporary = new File(copy.backupDirectory, baseName + ".part" + extension);
                    if (rar == null) createZip(copy.staging, targetNameRoot(copy.worldName), temporary);
                    else createRar(rar, copy.staging, temporary);
                    if (!temporary.isFile() || temporary.length() == 0L) throw new IOException("O arquivo compactado ficou vazio.");
                    moveReplace(temporary, target);
                    String cleanupError = removeOlderBackups(copy.backupDirectory, copy.worldName, target.getName());
                    deleteRecursively(copy.staging);
                    if (cleanupError == null) RESULTS.add(Result.success("Backup concluído: " + target.getName()));
                    else RESULTS.add(Result.warning("Backup concluído, mas não foi possível remover um backup antigo: " + cleanupError));
                } catch (Throwable error) {
                    if (temporary != null) temporary.delete();
                    deleteRecursively(copy.staging);
                    RESULTS.add(Result.failure("Falha ao compactar o backup: " + reason(error), false));
                }
            }
        }, "WorldBackup-Archive");
        archiveThread.setDaemon(true);
        archiveThread.start();
    }

    private static String targetNameRoot(String worldName) { return worldName; }

    private static File findWinRar() {
        java.util.List<File> candidates = new java.util.ArrayList<File>();
        String programFiles = System.getenv("ProgramFiles");
        String programFilesX86 = System.getenv("ProgramFiles(x86)");
        if (programFiles != null) candidates.add(new File(programFiles, "WinRAR/WinRAR.exe"));
        if (programFilesX86 != null) candidates.add(new File(programFilesX86, "WinRAR/WinRAR.exe"));
        String path = System.getenv("PATH");
        if (path != null) for (String folder : path.split(java.util.regex.Pattern.quote(File.pathSeparator))) {
            candidates.add(new File(folder, "WinRAR.exe"));
            candidates.add(new File(folder, "rar.exe"));
        }
        for (File candidate : candidates) if (candidate.isFile()) return candidate;
        return null;
    }

    private static void createRar(File executable, File staging, File output) throws Exception {
        String input = new File(staging, "*").getAbsolutePath();
        Process process = new ProcessBuilder(executable.getAbsolutePath(), "a", "-r", "-ep1", "-inul",
                output.getAbsolutePath(), input).redirectErrorStream(true).start();
        int exit = process.waitFor();
        if (exit != 0) throw new IOException("WinRAR encerrou com código " + exit + ".");
    }

    private static void createZip(File staging, String rootName, File output) throws IOException {
        ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(output)));
        try {
            addDirectoryToZip(staging, staging, rootName, zip);
        } finally { zip.close(); }
    }

    private static void addDirectoryToZip(File root, File current, String rootName, ZipOutputStream zip) throws IOException {
        File[] children = current.listFiles();
        if (children == null) throw new IOException("Não foi possível listar " + current.getAbsolutePath());
        java.util.Arrays.sort(children, new java.util.Comparator<File>() {
            @Override public int compare(File left, File right) { return left.getName().compareToIgnoreCase(right.getName()); }
        });
        if (current.equals(root)) {
            zip.putNextEntry(new ZipEntry(rootName + "/"));
            zip.closeEntry();
        }
        for (File child : children) {
            String relative = root.toPath().relativize(child.toPath()).toString().replace(File.separatorChar, '/');
            String entryName = rootName + "/" + relative;
            if (child.isDirectory()) {
                zip.putNextEntry(new ZipEntry(entryName + "/"));
                zip.closeEntry();
                addDirectoryToZip(root, child, rootName, zip);
            } else {
                zip.putNextEntry(new ZipEntry(entryName));
                BufferedInputStream input = new BufferedInputStream(new FileInputStream(child));
                try {
                    byte[] buffer = new byte[65536];
                    int count;
                    while ((count = input.read(buffer)) >= 0) if (count > 0) zip.write(buffer, 0, count);
                } finally { input.close(); }
                zip.closeEntry();
            }
        }
    }

    private static void copyDirectory(File source, File target) throws IOException {
        if (!source.isDirectory()) throw new IOException("A pasta do mundo não existe: " + source.getAbsolutePath());
        if (!target.exists() && !target.mkdirs()) throw new IOException("Não foi possível criar " + target.getAbsolutePath());
        File[] children = source.listFiles();
        if (children == null) throw new IOException("Não foi possível listar " + source.getAbsolutePath());
        for (File child : children) {
            if (child.getName().equalsIgnoreCase("session.lock")) continue;
            File destination = new File(target, child.getName());
            if (child.isDirectory()) copyDirectory(child, destination);
            else Files.copy(child.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
        }
    }

    private static void moveReplace(File source, File destination) throws IOException {
        try { Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException ignored) { Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING); }
    }

    private static String removeOlderBackups(File directory, String worldName, String keep) {
        File[] files = directory.listFiles();
        if (files == null) return "não foi possível listar a pasta de backups";
        String prefix = worldName + "_";
        String firstFailure = null;
        for (File file : files) {
            if (file.getName().equals(keep) || !file.getName().startsWith(prefix)
                    || !(file.getName().endsWith(".zip") || file.getName().endsWith(".rar"))) continue;
            if (!deleteRecursively(file) && firstFailure == null) firstFailure = file.getName();
        }
        return firstFailure;
    }

    private static boolean deleteRecursively(File file) {
        if (file == null || !file.exists()) return true;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) if (!deleteRecursively(child)) return false;
        }
        return file.delete() || !file.exists();
    }

    private static void finish(MinecraftServer server, BackupStateData data, boolean success, String message) {
        finish(server, data, success, message, false);
    }

    private static void finish(MinecraftServer server, BackupStateData data, boolean success, String message, boolean warning) {
        running = false;
        status = message == null ? "" : message;
        if (success) data.completed(System.currentTimeMillis());
        else {
            data.nextBackupAt = data.enabled ? System.currentTimeMillis() + data.intervalHours * 60L * 60L * 1000L : 0L;
            data.markDirty();
        }
        String prefix = warning ? "§e[Backup] Aviso: " : (success ? "§a[Backup] " : "§c[Backup] Erro: ");
        WorldBackupEvents.broadcastChat(server, prefix + status);
        publish(server, data);
    }

    public static void publish(MinecraftServer server, BackupStateData data) {
        WorldBackupNetwork.broadcast(new BackupStateMessage(data.enabled, running, data.intervalHours, data.lastBackup, status));
    }

    private static String reason(Throwable error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty() ? error.getClass().getSimpleName() : message;
    }

    private static final class Result {
        final boolean snapshotReady, success, mustReenableSaving, warning;
        final File staging, backupDirectory;
        final String worldName, stamp, message;
        private Result(boolean snapshotReady, boolean success, boolean mustReenableSaving, boolean warning, File staging,
                       File backupDirectory, String worldName, String stamp, String message) {
            this.snapshotReady = snapshotReady; this.success = success; this.mustReenableSaving = mustReenableSaving;
            this.warning = warning;
            this.staging = staging; this.backupDirectory = backupDirectory; this.worldName = worldName;
            this.stamp = stamp; this.message = message;
        }
        static Result copyReady(File staging, File directory, String worldName, String stamp) {
            return new Result(true, false, true, false, staging, directory, worldName, stamp, "");
        }
        static Result success(String message) { return new Result(false, true, false, false, null, null, null, null, message); }
        static Result warning(String message) { return new Result(false, true, false, true, null, null, null, null, message); }
        static Result failure(String message, boolean mustReenableSaving) {
            return new Result(false, false, mustReenableSaving, false, null, null, null, null, message);
        }
    }
}
