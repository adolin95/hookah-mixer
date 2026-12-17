package com.hookahmixer.catalog;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.jsoup.Jsoup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Reads which packs aladinkyiv.com has in stock, in the background. The listing shows packs in stock first,
 * so the scan stops after the pages where none is left: about 35 pages instead of every product page.
 */
@Service
public class StockScan {

    public record Status(boolean running, int pages, int found, String error) {
    }

    private static final Logger log = LoggerFactory.getLogger(StockScan.class);
    private static final int MAX_PAGES = 300;
    /** Pages in a row without a pack in stock after which the scan ends. */
    private static final int SOLD_OUT_PAGES = 2;

    private final StockRepository repository;
    private final String listingUrl;
    private final Duration delay;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile Status status = new Status(false, 0, 0, null);

    public StockScan(StockRepository repository,
                     @Value("${aladin.stock-url}") String listingUrl,
                     @Value("${aladin.delay}") Duration delay) {
        this.repository = repository;
        this.listingUrl = listingUrl;
        this.delay = delay;
    }

    public Status status() {
        return status;
    }

    /** Does nothing if a scan is already running. */
    public void start() {
        if (running.compareAndSet(false, true)) {
            status = new Status(true, 0, 0, null);
            Thread.ofVirtual().name("stock-scan").start(this::run);
        }
    }

    private void run() {
        String error = null;
        try {
            List<StockCard> inStock = scan();
            repository.replace(inStock);
            log.info("Stock scan finished: {} packs in stock", inStock.size());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            error = "Сканування перервано";
        } catch (Exception e) {
            log.error("Stock scan failed", e);
            error = "Сканування зупинено, наявність не змінилася: " + e.getMessage();
        } finally {
            status = new Status(false, status.pages(), status.found(), error);
            running.set(false);
        }
    }

    private List<StockCard> scan() throws IOException, InterruptedException {
        List<StockCard> inStock = new ArrayList<>();
        int soldOutPages = 0;
        for (int page = 1; page <= MAX_PAGES && soldOutPages < SOLD_OUT_PAGES; page++) {
            List<StockCard> cards = StockPageParser.parse(Jsoup.connect(listingUrl + "?page=" + page)
                    .userAgent("Mozilla/5.0 (compatible; personal-catalog-sync)")
                    .timeout(30_000)
                    .maxBodySize(0)
                    .get());
            if (cards.isEmpty()) {
                break;
            }
            List<StockCard> available = cards.stream().filter(StockCard::inStock).toList();
            inStock.addAll(available);
            soldOutPages = available.isEmpty() ? soldOutPages + 1 : 0;
            status = new Status(true, page, inStock.size(), null);
            Thread.sleep(delay);
        }
        if (inStock.isEmpty()) {
            throw new IOException("на сайті не знайдено жодного товару в наявності");
        }
        return inStock;
    }
}
