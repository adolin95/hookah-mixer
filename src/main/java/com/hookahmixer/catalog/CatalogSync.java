package com.hookahmixer.catalog;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.jsoup.Connection;
import org.jsoup.HttpStatusException;
import org.jsoup.Jsoup;
import org.jsoup.parser.Parser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Copies the tobacco catalogue of aladinkyiv.com into the local database, in the background. */
@Service
public class CatalogSync {

    public record Status(boolean running, int done, int total, int failed, String error) {
    }

    private static final Logger log = LoggerFactory.getLogger(CatalogSync.class);
    private static final Pattern PACK_WEIGHT = Pattern.compile("-?\\d+-?(gramm|gr|hr|g|kg)(?=-|$).*$");
    private static final int MAX_FAILURES_IN_A_ROW = 15;

    private final TobaccoRepository repository;
    private final String sitemapUrl;
    private final Duration delay;
    private final Duration refreshAfter;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile Status status = new Status(false, 0, 0, 0, null);

    public CatalogSync(TobaccoRepository repository,
                       @Value("${aladin.sitemap-url}") String sitemapUrl,
                       @Value("${aladin.delay}") Duration delay,
                       @Value("${aladin.refresh-after}") Duration refreshAfter) {
        this.repository = repository;
        this.sitemapUrl = sitemapUrl;
        this.delay = delay;
        this.refreshAfter = refreshAfter;
    }

    public Status status() {
        return status;
    }

    /** Does nothing if a sync is already running. */
    public void start() {
        if (running.compareAndSet(false, true)) {
            status = new Status(true, 0, 0, 0, null);
            Thread.ofVirtual().name("catalog-sync").start(this::run);
        }
    }

    private void run() {
        String error = null;
        try {
            syncAll();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            error = "Оновлення перервано";
        } catch (Exception e) {
            log.error("Catalogue sync failed", e);
            error = "Оновлення зупинено: " + e.getMessage();
        } finally {
            status = new Status(false, status.done(), status.total(), status.failed(), error);
            running.set(false);
        }
    }

    private void syncAll() throws IOException, InterruptedException {
        List<String> sitemap = fetch(sitemapUrl).parser(Parser.xmlParser()).get().select("loc").eachText();
        Set<String> fresh = repository.urlsScrapedWithin(refreshAfter);
        List<List<String>> flavours = packsByFlavour(sitemap).stream()
                .filter(packs -> packs.stream().noneMatch(fresh::contains))
                .toList();
        log.info("Catalogue sync: {} flavours to read", flavours.size());

        int done = 0;
        int failed = 0;
        int failedInARow = 0;
        for (List<String> packs : flavours) {
            try {
                readFirstAvailable(packs);
                failedInARow = 0;
            } catch (IOException e) {
                log.warn("Cannot read {}: {}", packs.getFirst(), e.toString());
                failed++;
                if (++failedInARow == MAX_FAILURES_IN_A_ROW) {
                    throw new IOException("сайт не відповідає", e);
                }
            }
            status = new Status(true, ++done, flavours.size(), failed, null);
            Thread.sleep(delay);
        }
        log.info("Catalogue sync finished: {} flavours, {} failed", done, failed);
    }

    /** The sitemap also lists removed products, which answer 404. */
    private void readFirstAvailable(List<String> packs) throws IOException, InterruptedException {
        for (String url : packs) {
            try {
                AladinPageParser.parse(fetch(url).get()).ifPresent(tobacco -> repository.save(tobacco, inBothLanguages(packs)));
                return;
            } catch (HttpStatusException e) {
                if (e.getStatusCode() != 404) {
                    throw e;
                }
                Thread.sleep(delay);
            }
        }
    }

    /** A Ukrainian page is the Russian one with "/ua/" after the host. */
    static List<String> inBothLanguages(List<String> urls) {
        return urls.stream()
                .flatMap(url -> Stream.of(url, url.replace("aladinkyiv.com/ua/", "aladinkyiv.com/")))
                .distinct()
                .toList();
    }

    private static Connection fetch(String url) {
        // the sitemap is larger than jsoup's default body limit
        return Jsoup.connect(url)
                .userAgent("Mozilla/5.0 (compatible; personal-catalog-sync)")
                .timeout(30_000)
                .maxBodySize(0);
    }

    /** The shop has a page per pack size; one of them is enough. */
    static Collection<List<String>> packsByFlavour(List<String> sitemap) {
        Map<String, List<String>> byFlavour = new LinkedHashMap<>();
        for (String url : sitemap) {
            if (url.contains("/tabak-dlya-kalyana/") && url.endsWith(".html")) {
                byFlavour.computeIfAbsent(flavourSlug(url), key -> new ArrayList<>()).add(url);
            }
        }
        return byFlavour.values();
    }

    /** The last part of a product address without the pack weight: the same for every pack of a flavour. */
    static String flavourSlug(String url) {
        String slug = url.substring(url.lastIndexOf('/') + 1).replaceFirst("\\.html$", "");
        return PACK_WEIGHT.matcher(slug).replaceFirst("");
    }
}
