// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.motd;

import com.velocitypowered.api.util.Favicon;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.FileImageInputStream;
import javax.imageio.stream.ImageInputStream;
import org.slf4j.Logger;

public final class MaintenanceIcon {

    public static final String FILE_NAME = "maintenance-icon.png";
    private static final int SIZE = 64;

    private final Path file;
    private final Logger logger;
    private volatile Optional<Favicon> icon = Optional.empty();

    public MaintenanceIcon(Path folder, Logger logger) {
        this.file = folder.resolve(FILE_NAME);
        this.logger = logger;
        reload();
    }

    public Optional<Favicon> icon() {
        return icon;
    }

    public void reload() {
        icon = read();
    }

    private Optional<Favicon> read() {
        if (Files.notExists(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(load());
        } catch (IOException | RuntimeException e) {
            logger.warn("{} is not used, the server list keeps its normal icon. It has to be a PNG image of 64x64"
                    + " pixels: {}", FILE_NAME, e.getMessage());
            return Optional.empty();
        }
    }

    private Favicon load() throws IOException {
        ImageReader png = ImageIO.getImageReadersByFormatName("png").next();
        try (ImageInputStream input = new FileImageInputStream(file.toFile())) {
            png.setInput(input, true, true);
            int width = png.getWidth(0);
            int height = png.getHeight(0);
            if (width != SIZE || height != SIZE) {
                throw new IOException("this one has " + width + "x" + height);
            }
            return Favicon.create(png.read(0));
        } finally {
            png.dispose();
        }
    }
}
