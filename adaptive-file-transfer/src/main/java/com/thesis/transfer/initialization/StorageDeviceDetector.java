package com.thesis.transfer.initialization;

import com.thesis.transfer.model.StorageInfo;
import com.thesis.transfer.model.StorageType;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Read-only detection of the destination device. It never modifies, formats or erases a device. */
public class StorageDeviceDetector {

    private static final Logger LOG = LoggerFactory.getLogger(StorageDeviceDetector.class);

    public StorageInfo detect(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) throw new IOException("Destination is not an existing directory: " + directory);
        Path real = directory.toRealPath();
        FileStore store = Files.getFileStore(real);
        String fs = store.type();
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        StorageType type = StorageType.UNKNOWN;
        String note = "Device type could not be determined";
        try {
            String lower = fs.toLowerCase(Locale.ROOT);
            if (real.toString().startsWith("\\\\") || lower.startsWith("nfs") || lower.equals("cifs") || lower.startsWith("smb")) {
                type = StorageType.NETWORK;
                note = "Network file system";
            } else if (os.startsWith("windows")) {
                type = windows(real, store);
                note = "Windows volume query";
            } else if (os.startsWith("linux")) {
                type = linux(store.name());
                note = "Linux sysfs query";
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("Storage detection failed: {}", e.toString());
        }
        if (type == StorageType.UNKNOWN) note = "Device type could not be determined; select it manually if known";
        return new StorageInfo(type, store.name(), fs, store.getUsableSpace(), note);
    }

    private StorageType windows(Path path, FileStore store) throws IOException {
        try {
            if (Boolean.TRUE.equals(store.getAttribute("volume:isRemovable"))) return StorageType.PORTABLE;
        } catch (UnsupportedOperationException | IllegalArgumentException e) {
            LOG.debug("volume:isRemovable not available", e);
        }
        String root = path.getRoot().toString();
        if (root.length() < 2 || root.charAt(1) != ':' || !Character.isLetter(root.charAt(0))) return StorageType.UNKNOWN;
        String script = "$d = Get-Partition -DriveLetter " + root.charAt(0) + " | Get-Disk; "
                + "$p = Get-PhysicalDisk | Where-Object { $_.DeviceId -eq [string]$d.Number }; "
                + "Write-Output ('{0};{1}' -f $p.MediaType, $d.BusType)";
        Process process = new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command", script)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            if (!process.waitFor(10, TimeUnit.SECONDS)) return StorageType.UNKNOWN;
            String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).toUpperCase(Locale.ROOT);
            if (out.contains("USB") || out.contains(";SD") || out.contains(";MMC")) return StorageType.PORTABLE;
            if (out.contains("SSD") || out.contains("NVME")) return StorageType.SSD;
            if (out.contains("HDD")) return StorageType.HDD;
            return StorageType.UNKNOWN;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return StorageType.UNKNOWN;
        } finally {
            process.destroy();
        }
    }

    private StorageType linux(String device) throws IOException {
        if (!device.startsWith("/dev/")) return StorageType.UNKNOWN;
        Path node = Path.of(device).toRealPath().getFileName();
        Path sys = Path.of("/sys/class/block").resolve(node).toRealPath();
        if (Files.exists(sys.resolve("partition"))) sys = sys.getParent();
        if (sys.toString().contains("/usb") || flag(sys.resolve("removable"))) return StorageType.PORTABLE;
        Path rotational = sys.resolve("queue/rotational");
        if (!Files.exists(rotational)) return StorageType.UNKNOWN;
        return flag(rotational) ? StorageType.HDD : StorageType.SSD;
    }

    private boolean flag(Path file) throws IOException {
        return Files.exists(file) && Files.readString(file).trim().equals("1");
    }
}
