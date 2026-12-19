package com.example.jaehaeieum.evidence;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

@Component
@EnableConfigurationProperties(StorageProperties.class)
public class LocalEvidenceStorage implements EvidenceStorage {

    private final Path root;

    public LocalEvidenceStorage(StorageProperties properties) {
        String dir = properties.localDir() == null || properties.localDir().isBlank() ? "./data/uploads" : properties.localDir();
        this.root = Path.of(dir).toAbsolutePath().normalize();
    }

    @Override
    public String store(InputStream content, String originalFilename) {
        LocalDate today = LocalDate.now();
        String key = "evidence/%d/%02d/%s%s".formatted(today.getYear(), today.getMonthValue(), UUID.randomUUID(),
                extension(originalFilename));
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            Files.copy(content, target);
        } catch (IOException e) {
            throw new UncheckedIOException("사진 저장 실패: " + key, e);
        }
        return key;
    }

    @Override
    public Resource load(String storageKey) {
        return new FileSystemResource(resolve(storageKey));
    }

    private Path resolve(String key) {
        Path path = root.resolve(key).normalize();
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("잘못된 storageKey: " + key);
        }
        return path;
    }

    private static String extension(String filename) {
        if (filename == null) return "";
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) return "";
        String ext = filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        return ext.matches("[a-z0-9]{1,5}") ? "." + ext : "";
    }
}
