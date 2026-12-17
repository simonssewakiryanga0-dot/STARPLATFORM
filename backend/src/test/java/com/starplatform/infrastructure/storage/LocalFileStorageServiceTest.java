package com.starplatform.infrastructure.storage;

import com.starplatform.common.exception.BusinessValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalFileStorageServiceTest {

    @TempDir
    Path tempDir;

    private LocalFileStorageService storageService;

    @BeforeEach
    void setUp() {
        StorageProperties props = new StorageProperties();
        props.setLocalPath(tempDir.toString());
        props.setMaxImageBytes(1024 * 1024); // 1 MB for test
        storageService = new LocalFileStorageService(props);
    }

    @Test
    void storesValidPngImageAndLoadsItBack() {
        byte[] validPngHeader = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13};
        MockMultipartFile file = new MockMultipartFile("file", "school-logo.png", "image/png", validPngHeader);

        String key = storageService.storeImage("institutions/test-school/logo", file);

        assertThat(key).startsWith("institutions/test-school/logo/").endsWith(".png");
        assertThat(storageService.loadAsResource(key).exists()).isTrue();
    }

    @Test
    void rejectsDisguisedScriptRenamedAsPng() {
        byte[] fakePng = "<script>alert('xss')</script>".getBytes();
        MockMultipartFile file = new MockMultipartFile("file", "evil.png", "image/png", fakePng);

        assertThatThrownBy(() -> storageService.storeImage("institutions/test/logo", file))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("valid PNG, JPEG, or WebP");
    }

    @Test
    void blocksPathTraversalOnLoad() {
        assertThatThrownBy(() -> storageService.loadAsResource("../../etc/passwd"))
                .isInstanceOf(BusinessValidationException.class);
    }
}
