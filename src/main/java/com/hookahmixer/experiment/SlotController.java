package com.hookahmixer.experiment;

import java.util.List;
import java.util.Set;

import com.hookahmixer.catalog.TobaccoRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/slots")
public class SlotController {

    public record SlotRequest(String name, List<SlotRepository.Item> items) {
    }

    public record Created(long id) {
    }

    private final SlotRepository slots;
    private final TobaccoRepository tobaccos;

    public SlotController(SlotRepository slots, TobaccoRepository tobaccos) {
        this.slots = slots;
        this.tobaccos = tobaccos;
    }

    @GetMapping
    public List<Slot> list() {
        return slots.findAll();
    }

    @PostMapping
    public Created create(@RequestBody SlotRequest request) {
        return new Created(slots.create(name(request)));
    }

    @GetMapping("/{id}/items")
    public List<SlotItem> items(@PathVariable long id) {
        Set<Long> fromHome = slots.fromHome(id);
        return tobaccos.findInSlot(id).stream()
                .map(tobacco -> new SlotItem(tobacco, fromHome.contains(tobacco.id())))
                .toList();
    }

    @PutMapping("/{id}")
    public void save(@PathVariable long id, @RequestBody SlotRequest request) {
        List<SlotRepository.Item> items = request.items() == null ? List.of() : request.items();
        if (!slots.save(id, name(request), items)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Такого слота немає");
        }
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable long id) {
        slots.delete(id);
    }

    private static String name(SlotRequest request) {
        String name = request.name() == null ? "" : request.name().strip();
        if (name.isEmpty() || name.length() > 60) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Назва слота: від 1 до 60 символів");
        }
        return name;
    }
}
