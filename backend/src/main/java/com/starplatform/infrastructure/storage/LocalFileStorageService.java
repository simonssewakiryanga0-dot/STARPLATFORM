package com.starplatform.infrastructure.storage;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ResourceNotFoundException;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.UUID;

/**
 * Secure file storage service validating file size, extension, actual binary magic bytes,
 * and path-traversal safety before writing files to disk.
 * Ensures schools upload their own original logos and photographs safely.
 */
@Service
public class LocalFileStorageService {

    private static final Set<String> ALLOWED_IMAGE_EXTENSIONS = Set.of("png", "jpg", "jpeg", "webp");

    private final Path rootPath;
    private final long maxImageBytes;

    public LocalFileStorageService(StorageProperties properties) {
        this.rootPath = Paths.get(properties.getLocalPath()).toAbsolutePath().normalize();
        this.maxImageBytes = properties.getMaxImageBytes();
    }

    public String storeImage(String categoryFolder, MultipartFile file) {
        return storeImage(categoryFolder, file, maxImageBytes);
    }

    public String storeImage(String categoryFolder, MultipartFile file, long maxBytesLimit) {
        long effectiveLimit = maxBytesLimit > 0 ? Math.min(maxBytesLimit, maxImageBytes) : maxImageBytes;
        if (file == null || file.isEmpty()) {
            throw new BusinessValidationException("EMPTY_FILE", "Uploaded image file cannot be empty");
        }
        if (file.getSize() > effectiveLimit) {
            long mb = Math.max(1L, effectiveLimit / (1024L * 1024L));
            throw new BusinessValidationException(
                    "FILE_TOO_LARGE",
                    "Image file exceeds the maximum permitted size of " + mb + " MB"
            );
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BusinessValidationException("FILE_READ_ERROR", "Unable to read uploaded image file");
        }

        String detectedExtension = detectImageFormatByMagicBytes(bytes);
        if (detectedExtension == null) {
            throw new BusinessValidationException(
                    "INVALID_IMAGE_CONTENT",
                    "Uploaded file is not a valid PNG, JPEG, or WebP image"
            );
        }

        String originalExtension = extractExtension(file.getOriginalFilename());
        if (originalExtension != null && !ALLOWED_IMAGE_EXTENSIONS.contains(originalExtension)) {
            throw new BusinessValidationException(
                    "INVALID_FILE_EXTENSION",
                    "Only PNG, JPG, JPEG, and WebP image extensions are allowed"
            );
        }

        String safeFolder = sanitizeFolder(categoryFolder);
        String filename = UUID.randomUUID() + "." + detectedExtension;
        String storageKey = safeFolder + "/" + filename;

        Path targetPath = resolveSafePath(storageKey);
        try {
            Files.createDirectories(targetPath.getParent());
            Files.copy(file.getInputStream(), targetPath, StandardCopyOption.REPLACE_EXISTING);
            return storageKey;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to store uploaded file", ex);
        }
    }

    public Resource loadAsResource(String storageKey) {
        Path filePath = resolveSafePath(storageKey);
        if (!Files.exists(filePath) || !Files.isRegularFile(filePath)) {
            throw new ResourceNotFoundException("FILE_NOT_FOUND", "Requested file was not found");
        }
        try {
            return new UrlResource(filePath.toUri());
        } catch (MalformedURLException ex) {
            throw new ResourceNotFoundException("FILE_NOT_FOUND", "Requested file cannot be loaded");
        }
    }

    public org.springframework.http.MediaType detectMediaType(String storageKey) {
        if (storageKey != null) {
            String lower = storageKey.toLowerCase();
            if (lower.endsWith(".png")) {
                return org.springframework.http.MediaType.IMAGE_PNG;
            }
            if (lower.endsWith(".webp")) {
                return org.springframework.http.MediaType.parseMediaType("image/webp");
            }
        }
        return org.springframework.http.MediaType.IMAGE_JPEG;
    }

    public void deleteIfExists(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return;
        }
        try {
            Path filePath = resolveSafePath(storageKey);
            Files.deleteIfExists(filePath);
        } catch (IOException | BusinessValidationException ignored) {
            // Best-effort cleanup of replaced or removed file
        }
    }

    private Path resolveSafePath(String storageKey) {
        if (storageKey == null || storageKey.isBlank() || storageKey.contains("..")) {
            throw new BusinessValidationException("INVALID_STORAGE_KEY", "Invalid file storage path");
        }
        Path resolved = rootPath.resolve(storageKey).normalize();
        if (!resolved.startsWith(rootPath)) {
            throw new BusinessValidationException("INVALID_STORAGE_KEY", "Path traversal attempt blocked");
        }
        return resolved;
    }

    private String sanitizeFolder(String folder) {
        String cleaned = folder == null ? "general" : folder.replace("\\", "/").replaceAll("[^a-zA-Z0-9/_-]", "");
        cleaned = cleaned.replaceAll("/+", "/").replaceAll("^/|/$", "");
        if (cleaned.isEmpty() || cleaned.contains("..")) {
            throw new BusinessValidationException("INVALID_STORAGE_FOLDER", "Invalid storage category");
        }
        return cleaned;
    }

    private String extractExtension(String filename) {
        if (filename == null || !filename.contains(".")) {
            return null;
        }
        return filename.substring(filename.lastIndexOf('.') + 1).toLowerCase();
    }

    /**
     * Inspects actual binary file headers (magic bytes) so renamed scripts/executables are rejected.
     */
    private String detectImageFormatByMagicBytes(byte[] data) {
        if (data.length < 12) {
            return null;
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((data[0] & 0xFF) == 0x89 && data[1] == 0x50 && data[2] == 0x4E && data[3] == 0x47) {
            return "png";
        }
        // JPEG: FF D8 FF
        if ((data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        // WebP: RIFF....WEBP
        if (data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
            return "webp";
        }
        return null;
    }
}
