package com.hookahmixer.catalog;

import java.util.List;

/** A brand and its lines, for example "420" with "420 Classic Line" and "420 Light Line". */
public record Brand(String name, List<String> lines) {
}
