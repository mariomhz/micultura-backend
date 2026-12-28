package com.micultura.backend.importer;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Downloads pages one at a time, with a pause so the venues' sites are not strained. */
@Component
public class PageFetcher {

    private static final String USER_AGENT = "EventImporter/1.0";
    private static final int TIMEOUT_MS = 20_000;
    private static final long PAUSE_MS = 700;

    public Document html(String url) throws IOException {
        pause();
        return Jsoup.connect(url).userAgent(USER_AGENT).timeout(TIMEOUT_MS).maxBodySize(0).get();
    }

    public String text(String url) throws IOException {
        pause();
        byte[] body = Jsoup.connect(url).userAgent(USER_AGENT).timeout(TIMEOUT_MS)
                .ignoreContentType(true).maxBodySize(0).execute().bodyAsBytes();
        String text = new String(body, StandardCharsets.UTF_8);
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    private static void pause() throws IOException {
        try {
            Thread.sleep(PAUSE_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Import interrupted", e);
        }
    }
}
