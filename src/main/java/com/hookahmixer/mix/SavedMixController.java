package com.hookahmixer.mix;

import java.util.HashSet;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/saved-mixes")
public class SavedMixController {

    /** verdict: LIKED when missing. */
    public record SaveRequest(int confidence, List<SavedMixRepository.Part> components, SavedMix.Verdict verdict) {
    }

    /** Fields left out stay as they are. */
    public record UpdateRequest(String note, SavedMix.Verdict verdict) {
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

    @PostMapping
    public Saved save(@RequestBody SaveRequest request) {
        List<SavedMixRepository.Part> parts = request.components() == null ? List.of() : request.components();
        boolean distinct = new HashSet<>(parts.stream().map(SavedMixRepository.Part::tobaccoId).toList()).size() == parts.size();
        if (parts.size() < 2 || !distinct || parts.stream().anyMatch(part -> part.percent() <= 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "У міксі має бути хоча б два різні смаки");
        }
        SavedMix.Verdict verdict = request.verdict() == null ? SavedMix.Verdict.LIKED : request.verdict();
        return new Saved(repository.save(request.confidence(), parts, verdict));
    }

    @PatchMapping("/{id}")
    public void update(@PathVariable long id, @RequestBody UpdateRequest request) {
        if (request.note() != null && request.note().length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Нотатка задовга: до 500 символів");
        }
        repository.update(id, request.note(), request.verdict());
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable long id) {
        repository.delete(id);
    }
}
