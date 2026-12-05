package com.hookahmixer.mix;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.hookahmixer.catalog.Shelf;
import com.hookahmixer.catalog.Tobacco;
import com.hookahmixer.catalog.TobaccoRepository;
import com.hookahmixer.experiment.SlotRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class MixController {

    /**
     * home: use the flavours at home; slotId: an experiment slot, may be null.
     * strength is the target strength of the mix from 0 to 100, see the skill.
     */
    public record Request(boolean home, Long slotId, String wish, Integer strength) {
    }

    private static final int DEFAULT_STRENGTH = 70;

    public record Prompt(String prompt) {
    }

    private static final Logger log = LoggerFactory.getLogger(MixController.class);

    private final TobaccoRepository repository;
    private final SavedMixRepository savedMixes;
    private final Mixologist mixologist;
    private final SlotRepository slots;

    public MixController(TobaccoRepository repository, SavedMixRepository savedMixes, Mixologist mixologist,
                         SlotRepository slots) {
        this.repository = repository;
        this.savedMixes = savedMixes;
        this.mixologist = mixologist;
        this.slots = slots;
    }

    @PostMapping("/api/mixes/prompt")
    public Prompt prompt(@RequestBody Request request) {
        return new Prompt(mixologist.promptForChat(stock(request), savedMixes.findAll(), wish(request), strength(request)));
    }

    @PostMapping("/api/mixes")
    public List<Mix> suggest(@RequestBody Request request) {
        List<Tobacco> inStock = stock(request);
        List<SavedMix> history = savedMixes.findAll();
        try {
            List<Mix> mixes = withoutRepeats(mixologist.suggest(inStock, history, wish(request), strength(request)), history);
            if (mixes.isEmpty()) {
                throw new IllegalStateException("Не вдалося скласти мікси, спробуй ще раз");
            }
            String slot = request.slotId() == null ? null : slots.findName(request.slotId()).orElse(null);
            return mixes.stream().map(mix -> mix.withSlot(slot)).toList();
        } catch (UnauthorizedException e) {
            throw failure("Claude не прийняв ключ. Перевір ANTHROPIC_API_KEY у файлі .env", e);
        } catch (RateLimitException e) {
            throw failure("Забагато запитів до Claude, спробуй за хвилину", e);
        } catch (AnthropicIoException e) {
            throw failure("Немає зв'язку з Claude", e);
        } catch (AnthropicException | IllegalStateException e) {
            throw failure(e.getMessage(), e);
        }
    }

    private List<Tobacco> stock(Request request) {
        if (!request.home() && request.slotId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Обери хоча б один набір смаків");
        }
        // ordered by id so that the same sets always give the same prompt, which keeps the cache
        Map<Long, Tobacco> byId = new TreeMap<>();
        if (request.home()) {
            repository.findOnShelf(Shelf.MAIN).forEach(t -> byId.put(t.id(), t));
        }
        if (request.slotId() != null) {
            repository.findInSlot(request.slotId()).forEach(t -> byId.put(t.id(), t));
        }
        List<Tobacco> inStock = List.copyOf(byId.values());
        if (inStock.size() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Для міксу потрібно хоча б два смаки");
        }
        return inStock;
    }

    /** Claude is asked not to repeat saved or rejected mixes; this makes sure of it. */
    static List<Mix> withoutRepeats(List<Mix> mixes, List<SavedMix> history) {
        Set<Set<Long>> known = history.stream().map(SavedMix::tobaccoIds).collect(Collectors.toSet());
        return mixes.stream()
                .filter(mix -> {
                    Set<Long> ids = mix.components().stream().map(c -> c.tobacco().id()).collect(Collectors.toSet());
                    boolean repeat = known.contains(ids);
                    if (repeat) {
                        log.info("Dropped a repeated mix: {}", ids);
                    }
                    return !repeat;
                })
                .toList();
    }

    private static String wish(Request request) {
        return request.wish() == null ? "" : request.wish();
    }

    private static int strength(Request request) {
        return request.strength() == null ? DEFAULT_STRENGTH : Math.clamp(request.strength(), 0, 100);
    }

    private static ResponseStatusException failure(String message, Exception cause) {
        log.error("Mix request failed", cause);
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, message, cause);
    }
}
