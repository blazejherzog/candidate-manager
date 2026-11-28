package com.candidate_manager.catalog.infrastructure;

import org.springframework.core.io.ClassPathResource;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.GZIPInputStream;

final class CatalogResource {

    private CatalogResource() {
    }

    static BufferedReader openGzipped(String path) throws IOException {
        return new BufferedReader(new InputStreamReader(
                new GZIPInputStream(new ClassPathResource(path).getInputStream()), StandardCharsets.UTF_8));
    }

    static int checksumOf(String... paths) {
        CRC32 checksum = new CRC32();
        for (String path : paths) {
            try (InputStream content = new ClassPathResource(path).getInputStream()) {
                checksum.update(content.readAllBytes());
            } catch (IOException exception) {
                throw new UncheckedIOException("Cannot read catalog source " + path, exception);
            }
        }
        return (int) checksum.getValue();
    }
}
