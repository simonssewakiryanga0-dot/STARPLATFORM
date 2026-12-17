package com.starplatform.desktop.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppIconResourceTest {

    @Test
    void officialLogoJpgIsBundledOnClasspath() throws IOException {
        try (InputStream is = UiComponents.class.getResourceAsStream(UiComponents.OFFICIAL_LOGO_RESOURCE)) {
            assertNotNull(is, "Official STAR PLATFORM logo must exist at " + UiComponents.OFFICIAL_LOGO_RESOURCE);
            byte[] bytes = is.readAllBytes();
            assertTrue(bytes.length > 10_000, "Official STAR PLATFORM logo should be a valid non-empty image");
        }
    }

    @Test
    void windowsIcoLogoIsBundledWithValidIcoHeader() throws IOException {
        try (InputStream is = UiComponents.class.getResourceAsStream("/brand/star-platform-logo.ico")) {
            assertNotNull(is, "Windows .ico logo must exist at /brand/star-platform-logo.ico");
            byte[] bytes = is.readAllBytes();
            assertTrue(bytes.length > 10_000, "Windows .ico logo should be non-empty");
            // Standard Windows ICO header: 0x00 0x00 0x01 0x00
            assertEquals(0, bytes[0]);
            assertEquals(0, bytes[1]);
            assertEquals(1, bytes[2]);
            assertEquals(0, bytes[3]);
            assertTrue(bytes[4] >= 4, "ICO should contain multiple standard resolutions");
        }
    }
}
