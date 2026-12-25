// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.motd;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class MaintenanceIconTest {

    @TempDir
    Path folder;

    private final Logger logger = mock(Logger.class);

    private void image(int width, int height) throws IOException {
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB), "png",
                folder.resolve("maintenance-icon.png").toFile());
    }

    private void warned(int times) {
        verify(logger, times(times)).warn(anyString(), any(), any());
    }

    @Test
    void aMissingIconIsNormal() {
        assertTrue(new MaintenanceIcon(folder, logger).icon().isEmpty());
        verifyNoInteractions(logger);
    }

    @Test
    void anIconOfTheRightSizeIsUsed() throws IOException {
        image(64, 64);
        MaintenanceIcon icon = new MaintenanceIcon(folder, logger);
        assertTrue(icon.icon().orElseThrow().getBase64Url().startsWith("data:image/png;base64,"));
        verifyNoInteractions(logger);
    }

    @Test
    void aWrongSizeOrABrokenFileWarnsOnceAndKeepsTheNormalIcon() throws IOException {
        image(128, 128);
        MaintenanceIcon large = new MaintenanceIcon(folder, logger);
        assertTrue(large.icon().isEmpty());
        assertTrue(large.icon().isEmpty());
        warned(1);

        Files.writeString(folder.resolve("maintenance-icon.png"), "no image");
        assertTrue(new MaintenanceIcon(folder, logger).icon().isEmpty());
        warned(2);
    }

    @Test
    void aHugePictureIsRefusedBeforeItIsDecoded() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream png = new DataOutputStream(bytes);
        png.writeLong(0x89504E470D0A1A0AL);
        ByteBuffer header = ByteBuffer.allocate(17).put("IHDR".getBytes(StandardCharsets.US_ASCII)).putInt(30_000)
                .putInt(30_000).put((byte) 8).put((byte) 6);
        CRC32 crc = new CRC32();
        crc.update(header.array());
        png.writeInt(13);
        png.write(header.array());
        png.writeInt((int) crc.getValue());
        Files.write(folder.resolve("maintenance-icon.png"), bytes.toByteArray());

        assertTrue(new MaintenanceIcon(folder, logger).icon().isEmpty());
        verify(logger).warn(anyString(), any(), contains("30000x30000"));
    }

    @Test
    void onlyAPngIsAnIcon() throws IOException {
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "jpg",
                folder.resolve("maintenance-icon.png").toFile());
        assertTrue(new MaintenanceIcon(folder, logger).icon().isEmpty());
        warned(1);
    }

    @Test
    void onlyAReloadReadsTheFileAgain() throws IOException {
        MaintenanceIcon icon = new MaintenanceIcon(folder, logger);
        image(64, 64);
        assertTrue(icon.icon().isEmpty());
        icon.reload();
        assertFalse(icon.icon().isEmpty());

        Files.delete(folder.resolve("maintenance-icon.png"));
        assertFalse(icon.icon().isEmpty());
        icon.reload();
        assertTrue(icon.icon().isEmpty());
        verifyNoInteractions(logger);
    }
}
