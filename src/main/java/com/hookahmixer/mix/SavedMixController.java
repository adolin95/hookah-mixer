package com.hookahmixer.mix;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/saved-mixes")
public class SavedMixController {

    /**
     * verdict: LIKED when missing. No confidence means the guest made the mix by hand.
     * slot: the name of the experiment slot the mix came from, may be null.
     */
    public record SaveRequest(Integer confidence, List<SavedMixRepository.Part> components, SavedMix.Verdict verdict,
                              String slot) {
    }

    public record ComponentsRequest(List<SavedMixRepository.Part> components) {
    }

    /** Fields left out stay as they are; rating 0 removes the rating. */
    public record UpdateRequest(String note, SavedMix.Verdict verdict, BigDecimal rating) {
    }

    /** Saved mixes from the top down. */
    public record OrderRequest(List<Long> ids) {
    }

    public record Saved(long id) {
    }

    private final SavedMixRepository repository;

    public SavedMixController(SavedMixRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<SavedMix> list() {
        return repository.findAll();
    }

    /**
     * A mix suggested by Claude is saved once: saving it again only changes its verdict.
     * A mix made by hand must differ from every saved and rejected mix.
     */
    @PostMapping
    public Saved save(@RequestBody SaveRequest request) {
        List<SavedMixRepository.Part> parts = validParts(request.components());
        SavedMix.Verdict verdict = request.verdict() == null ? SavedMix.Verdict.LIKED : request.verdict();
        String slot = request.slot() == null || request.slot().isBlank() ? null : request.slot().strip();
        if (slot != null && slot.length() > 60) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Назва слота задовга: до 60 символів");
        }
        if (request.confidence() != null) {
            return new Saved(repository.save(request.confidence(), parts, verdict, slot));
        }
        try {
            return new Saved(repository.create(parts, verdict, slot));
        } catch (DuplicateKeyException e) {
            throw alreadySaved();
        }
    }

    @PutMapping("/{id}/components")
    public void replaceComponents(@PathVariable long id, @RequestBody ComponentsRequest request) {
        List<SavedMixRepository.Part> parts = validParts(request.components());
        try {
            if (!repository.replaceComponents(id, parts)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Мікс не знайдено: можливо, його вже видалили");
            }
        } catch (DuplicateKeyException e) {
            throw alreadySaved();
        }
    }

    private static List<SavedMixRepository.Part> validParts(List<SavedMixRepository.Part> components) {
        List<SavedMixRepository.Part> parts = components == null ? List.of() : components;
        boolean distinct = new HashSet<>(parts.stream().map(SavedMixRepository.Part::tobaccoId).toList()).size() == parts.size();
        if (parts.size() < 2 || !distinct || parts.stream().anyMatch(part -> part.percent() <= 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "У міксі має бути хоча б два різні смаки");
        }
        int total = parts.stream().mapToInt(SavedMixRepository.Part::percent).sum();
        if (total != 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Частки мають давати разом 100%, зараз " + total + "%");
        }
        return parts;
    }

    private static ResponseStatusException alreadySaved() {
        return new ResponseStatusException(HttpStatus.CONFLICT,
                "Такий мікс уже є в «Збережених» або «Не підходять». Зміни смаки чи пропорції.");
    }

    @PatchMapping("/{id}")
    public void update(@PathVariable long id, @RequestBody UpdateRequest request) {
        if (request.note() != null && request.note().length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Нотатка задовга: до 500 символів");
        }
        if (request.rating() != null && !validRating(request.rating())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Рейтинг — від 0,5 до 5 зірок із кроком 0,5");
        }
        repository.update(id, request.note(), request.verdict(), request.rating());
    }

    /** 0 (no rating) to 5 in half stars. */
    static boolean validRating(BigDecimal rating) {
        BigDecimal halves = rating.multiply(BigDecimal.TWO);
        return rating.signum() >= 0 && rating.compareTo(BigDecimal.valueOf(5)) <= 0 && halves.stripTrailingZeros().scale() <= 0;
    }

    @PutMapping("/order")
    public void reorder(@RequestBody OrderRequest request) {
        if (request.ids() == null || request.ids().size() != new HashSet<>(request.ids()).size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Порядок має містити кожен мікс один раз");
        }
        repository.reorder(request.ids());
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable long id) {
        repository.delete(id);
    }
}
