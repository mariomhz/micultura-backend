package com.micultura.backend.importer;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Helpers for the date and text formats used by the venues' sites. */
final class SpanishText {

    /** "01 feb 27", "18 sept 2027" */
    private static final Pattern DATE =
            Pattern.compile("(\\d{1,2})\\s+(\\p{L}{3,10})\\.?\\s+(\\d{4}|\\d{2})(?!\\d)");
    private static final List<String> MONTHS = List.of(
            "ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic");
    private static final int EXCERPT_LENGTH = 280;

    private SpanishText() {}

    static List<LocalDate> dates(String text) {
        List<LocalDate> dates = new ArrayList<>();
        Matcher m = DATE.matcher(text);
        while (m.find()) {
            int month = MONTHS.indexOf(m.group(2).substring(0, 3).toLowerCase(Locale.ROOT)) + 1;
            int year = Integer.parseInt(m.group(3));
            if (month == 0) continue;
            try {
                dates.add(LocalDate.of(year < 100 ? 2000 + year : year, month, Integer.parseInt(m.group(1))));
            } catch (DateTimeException e) {
                // not a real date, e.g. "31 feb"
            }
        }
        return dates;
    }

    /** Short quote of the official text; the full version stays on the source's page. */
    static String excerpt(String text) {
        String clean = text.replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
        if (clean.length() <= EXCERPT_LENGTH) return clean;
        int cut = clean.lastIndexOf(' ', EXCERPT_LENGTH);
        return clean.substring(0, cut > 0 ? cut : EXCERPT_LENGTH).replaceAll("[\\s,;:.]+$", "") + "…";
    }
}
