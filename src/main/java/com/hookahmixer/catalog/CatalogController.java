package com.hookahmixer.catalog;

import java.util.List;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class CatalogController {

    public record SyncInfo(CatalogSync.Status sync, long tobaccoCount) {
    }

    private static final int PAGE_SIZE = 60;

    private final TobaccoRepository repository;
    private final CatalogSync sync;

    public CatalogController(TobaccoRepository repository, CatalogSync sync) {
        this.repository = repository;
        this.sync = sync;
    }

    @GetMapping("/tobaccos")
    public List<Tobacco> search(@RequestParam(defaultValue = "") String q,
                                @RequestParam(defaultValue = "") String brand,
                                @RequestParam(defaultValue = "") String line,
                                @RequestParam(defaultValue = "0") int page) {
        return repository.search(q, brand, line, PAGE_SIZE, Math.max(0, page) * PAGE_SIZE);
    }

    @GetMapping("/brands")
    public List<Brand> brands() {
        return repository.brands();
    }

    @GetMapping("/shelves/{shelf}")
    public List<Tobacco> shelf(@PathVariable Shelf shelf) {
        return repository.findOnShelves(List.of(shelf));
    }

    @PutMapping("/shelves/{shelf}/{tobaccoId}")
    public void add(@PathVariable Shelf shelf, @PathVariable long tobaccoId) {
        repository.addToShelf(tobaccoId, shelf);
    }

    @DeleteMapping("/shelves/{shelf}/{tobaccoId}")
    public void remove(@PathVariable Shelf shelf, @PathVariable long tobaccoId) {
        repository.removeFromShelf(tobaccoId, shelf);
    }

    @GetMapping("/sync")
    public SyncInfo syncStatus() {
        return new SyncInfo(sync.status(), repository.count());
    }

    @PostMapping("/sync")
    public SyncInfo startSync() {
        sync.start();
        return syncStatus();
    }
}
