package com.hookahmixer.mix;

import java.util.List;

public record ShoppingPick(Offer offer, String reason, List<String> mixes) {
}
