package com.hookahmixer.experiment;

import com.hookahmixer.catalog.Tobacco;

/** fromHome: copied from the home shelf, so it follows the shelf when the slot is updated from home. */
public record SlotItem(Tobacco tobacco, boolean fromHome) {
}
