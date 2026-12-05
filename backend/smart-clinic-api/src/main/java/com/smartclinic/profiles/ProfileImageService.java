package com.smartclinic.profiles;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.documents.domain.MediaKind;
import com.smartclinic.documents.service.FileTypeDetector;
import com.smartclinic.documents.service.MalwareScanner;
import com.smartclinic.documents.storage.DocumentStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Stores optional profile photos: JPEG/PNG/WebP only (checked from the file's bytes), up to 2 MB, virus-scanned. */
@Service
public class ProfileImageService {
    public static final long MAX_BYTES = 2L * 1024 * 1024;
    private static final Set<String> ALLOWED = Set.of("image/jpeg", "image/png", "image/webp");
    private static final Logger log = LoggerFactory.getLogger(ProfileImageService.class);

    private final ProfileImageRepository images;
    private final DocumentStorage storage;
    private final MalwareScanner scanner;

    public ProfileImageService(ProfileImageRepository images, DocumentStorage storage, MalwareScanner scanner) {
        this.images = images;
        this.storage = storage;
        this.scanner = scanner;
    }

    public ProfileImage store(ProfileImage.OwnerType ownerType, String ownerId, MultipartFile file) {
        if (file == null || file.isEmpty()) throw new BusinessException(ErrorCode.FILE_EMPTY, "Choose a file to upload.");
        if (file.getSize() > MAX_BYTES) throw new BusinessException(ErrorCode.FILE_TOO_LARGE, "The photo must be 2 MB or smaller.");
        FileTypeDetector.Detected type;
        try (InputStream in = file.getInputStream()) {
            byte[] head = new byte[FileTypeDetector.HEAD_BYTES];
            int n = in.readNBytes(head, 0, head.length);
            type = FileTypeDetector.detect(head, n)
                    .filter(d -> d.kind() == MediaKind.IMAGE && ALLOWED.contains(d.contentType()))
                    .orElseThrow(() -> new BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE, "Use a JPG, PNG or WebP photo."));
        } catch (IOException e) {
            throw new IllegalStateException("Could not read upload", e);
        }
        MalwareScanner.Result scan;
        try (InputStream in = file.getInputStream()) {
            scan = scanner.scan(in);
        } catch (MalwareScanner.ScannerUnavailableException e) {
            throw new BusinessException(ErrorCode.SCANNER_UNAVAILABLE,
                    "The virus scanner is not available right now, so the file was not accepted. Try again in a few minutes.");
        } catch (IOException e) {
            throw new IllegalStateException("Could not read upload", e);
        }
        if (scan instanceof MalwareScanner.Infected) {
            throw new BusinessException(ErrorCode.DOCUMENT_BLOCKED, "This file contains a virus or malware and was rejected. It has not been saved.");
        }
        var img = new ProfileImage();
        img.setId(UUID.randomUUID().toString().replace("-", ""));
        img.setOwnerType(ownerType);
        img.setOwnerId(ownerId);
        img.setContentType(type.contentType());
        img.setSizeBytes(file.getSize());
        img.setStorageKey("profile-images/" + ownerType.name().toLowerCase() + "/" + ownerId + "/" + img.getId() + "." + type.extension());
        try (InputStream in = file.getInputStream()) {
            storage.put(img.getStorageKey(), in, file.getSize(), type.contentType());
        } catch (IOException e) {
            throw new IllegalStateException("Upload failed", e);
        }
        return images.save(img);
    }

    public Optional<ProfileImage> find(String id) {
        if (id == null || !id.matches("[a-f0-9]{32}")) return Optional.empty();
        return images.findById(id);
    }

    public InputStream open(ProfileImage img) { return storage.get(img.getStorageKey()); }

    /** Deletes this owner's images that are not in {@code keep}. */
    public void deleteUnused(ProfileImage.OwnerType ownerType, String ownerId, Collection<String> keep) {
        for (ProfileImage img : images.findByOwnerTypeAndOwnerId(ownerType, ownerId)) {
            if (keep.contains(img.getId())) continue;
            try {
                storage.delete(img.getStorageKey());
            } catch (RuntimeException e) {
                log.warn("Could not delete profile image file {}", img.getStorageKey(), e);
            }
            images.delete(img);
        }
    }

    public boolean belongsTo(String imageId, ProfileImage.OwnerType ownerType, String ownerId) {
        return imageId == null || find(imageId).map(i -> i.getOwnerType() == ownerType && i.getOwnerId().equals(ownerId)).orElse(false);
    }

    public static String url(String imageId) { return imageId == null ? null : "/api/v1/public/images/" + imageId; }
}
