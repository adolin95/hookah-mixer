package com.hookahmixer.mix;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.hookahmixer.catalog.Shelf;
import com.hookahmixer.catalog.StockRepository;
import com.hookahmixer.catalog.StockScan;
import com.hookahmixer.catalog.Tobacco;
import com.hookahmixer.catalog.TobaccoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The "Покупки" tab: scans what the shop has in stock and asks Claude what to buy. */
@RestController
@RequestMapping("/api/shop")
public class ShopController {

    /** slotId: what the guest has is an experiment slot; null means the flavours at home. */
    public record Request(Long slotId, String wish) {
    }

    public record Info(StockScan.Status scan, StockRepository.Summary stock) {
    }

    public record Prompt(String prompt) {
    }

    private static final Logger log = LoggerFactory.getLogger(ShopController.class);
    private static final int MAX_WISH = 1000;

    private final StockScan scan;
    private final StockRepository stock;
    private final TobaccoRepository tobaccos;
    private final SavedMixRepository savedMixes;
    private final ShopAdvisor advisor;

    public ShopController(StockScan scan, StockRepository stock, TobaccoRepository tobaccos,
                          SavedMixRepository savedMixes, ShopAdvisor advisor) {
        this.scan = scan;
        this.stock = stock;
        this.tobaccos = tobaccos;
        this.savedMixes = savedMixes;
        this.advisor = advisor;
    }

    @GetMapping
    public Info info() {
        return new Info(scan.status(), stock.summary());
    }

    @PostMapping("/scan")
    public Info startScan() {
        scan.start();
        return info();
    }

    @PostMapping("/prompt")
    public Prompt prompt(@RequestBody Request request) {
        List<Tobacco> owned = owned(request);
        return new Prompt(advisor.promptForChat(offers(owned), owned, savedMixes.findAll(), wish(request)));
    }

    @PostMapping("/picks")
    public List<ShoppingPick> picks(@RequestBody Request request) {
        List<Tobacco> owned = owned(request);
        List<Offer> offers = offers(owned);
        try {
            List<ShoppingPick> picks = advisor.advise(offers, owned, savedMixes.findAll(), wish(request));
            if (picks.isEmpty()) {
                throw new IllegalStateException("Під це побажання в наявності нічого не знайшлося, або Claude переплутав товари."
                        + " Спробуй ще раз або переформулюй побажання");
            }
            return picks;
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

    private List<Offer> offers(List<Tobacco> owned) {
        if (scan.status().running()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Зачекай, поки закінчиться сканування магазину");
        }
        List<Offer> offers = advisor.offers(owned);
        if (offers.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Спершу проскануй магазин");
        }
        return offers;
    }

    /** Home, or home plus the slot: a slot is what the guest can mix from on top of home. Ordered by id for the cache. */
    private List<Tobacco> owned(Request request) {
        Map<Long, Tobacco> byId = new TreeMap<>();
        tobaccos.findOnShelf(Shelf.MAIN).forEach(t -> byId.put(t.id(), t));
        if (request.slotId() != null) {
            tobaccos.findInSlot(request.slotId()).forEach(t -> byId.put(t.id(), t));
        }
        return List.copyOf(byId.values());
    }

    private static String wish(Request request) {
        String wish = request.wish() == null ? "" : request.wish().strip();
        return wish.substring(0, Math.min(wish.length(), MAX_WISH));
    }

    private static ResponseStatusException failure(String message, Exception cause) {
        log.error("Shopping request failed", cause);
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, message, cause);
    }
}
