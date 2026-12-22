package com.waterleak.waterproject.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;

@Service
public class ImageStorageService {
    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", ".jpg",
            "image/png", ".png",
            "image/webp", ".webp");
    private final Path uploadDirectory;

    public ImageStorageService(@Value("${aquaguard.upload-dir:uploads}") String uploadDirectory) {
        this.uploadDirectory = Paths.get(uploadDirectory).toAbsolutePath().normalize();
    }

    public String store(MultipartFile image) {
        if (image == null || image.isEmpty()) return null;
        if (image.getSize() > 10 * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Images must be 10 MB or smaller.");
        }
        String contentType = image.getContentType();
        String extension = contentType == null ? null : EXTENSIONS.get(contentType);
        if (extension == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Upload a JPEG, PNG, or WebP image.");
        }
        try {
            byte[] content = image.getBytes();
            if (!matchesImageSignature(content, contentType)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The uploaded file is not a valid image.");
            }
            Files.createDirectories(uploadDirectory);
            String filename = UUID.randomUUID() + extension;
            Path destination = uploadDirectory.resolve(filename).normalize();
            if (!destination.startsWith(uploadDirectory)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid image path.");
            }
            Files.write(destination, content);
            return "/uploads/" + filename;
        } catch (IOException ex) {
            throw new IllegalStateException("Could not save uploaded image.", ex);
        }
    }

    public void delete(String imageUrl) {
        if (imageUrl == null || imageUrl.isBlank() || !imageUrl.startsWith("/uploads/")) return;
        String filename = imageUrl.substring("/uploads/".length());
        if (filename.isBlank() || filename.equals(".") || filename.equals("..")
                || filename.contains("/") || filename.contains("\\")) {
            throw new IllegalArgumentException("Invalid uploaded image URL.");
        }
        Path imagePath = uploadDirectory.resolve(filename).normalize();
        if (!uploadDirectory.equals(imagePath.getParent())) {
            throw new IllegalArgumentException("Invalid uploaded image URL.");
        }
        try {
            Files.deleteIfExists(imagePath);
        } catch (IOException ex) {
            throw new IllegalStateException("Could not delete uploaded image.", ex);
        }
    }

    public Path getUploadDirectory() {
        return uploadDirectory;
    }

    private static boolean matchesImageSignature(byte[] bytes, String contentType) {
        if ("image/jpeg".equals(contentType)) {
            return bytes.length >= 3 && (bytes[0] & 0xff) == 0xff
                    && (bytes[1] & 0xff) == 0xd8 && (bytes[2] & 0xff) == 0xff;
        }
        if ("image/png".equals(contentType)) {
            byte[] signature = {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a};
            return bytes.length >= signature.length && Arrays.equals(signature, Arrays.copyOf(bytes, signature.length));
        }
        if ("image/webp".equals(contentType)) {
            return bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                    && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
        }
        return false;
    }
}
