package com.smartclinic.charting;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * WHO Child Growth Standards (birth to 5 years) through the LMS method:
 * z = ((X/M)^L − 1) / (L·S), and the measurement at a z-score is M·(1 + L·S·z)^(1/L).
 * Uses the official WHO expanded tables when they are installed in app.growth.tables-dir, otherwise a built-in
 * approximation at anchor months (callers show which one was used).
 */
@Component
public class GrowthReference {
    public enum Indicator { WFA, LHFA, HCFA }
    public enum Sex { BOYS, GIRLS }
    public record Lms(double month, double l, double m, double s) {}

    static final double MAX_MONTH = 60;
    static final double DAYS_PER_MONTH = 30.4375;
    private static final Logger log = LoggerFactory.getLogger(GrowthReference.class);

    private final Map<Indicator, Map<Sex, List<Lms>>> tables = new EnumMap<>(Indicator.class);
    private boolean official;

    @org.springframework.beans.factory.annotation.Autowired
    public GrowthReference(@Value("${app.growth.tables-dir:}") String dir) {
        loadBuiltIn();
        if (dir != null && !dir.isBlank()) loadOfficial(name -> {
            Path p = Files.exists(Path.of(dir, name + ".txt")) ? Path.of(dir, name + ".txt") : Path.of(dir, name + ".csv");
            return Files.exists(p) ? Files.readAllLines(p, StandardCharsets.UTF_8) : null;
        }, dir);
        else loadOfficial(name -> {
            for (String ext : new String[]{".txt", ".csv"}) {
                var r = new ClassPathResource("growth/who/" + name + ext);
                if (r.exists()) try (var in = r.getInputStream()) { return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList(); }
            }
            return null;
        }, "classpath:growth/who");
    }

    /** For tests. */
    GrowthReference() { this(""); }

    public boolean official() { return official; }

    public boolean covers(double months) { return months >= 0 && months <= MAX_MONTH; }

    public Double zScore(Indicator ind, Sex sex, double months, double value) {
        Lms p = at(ind, sex, months);
        if (p == null || value <= 0) return null;
        double z = Math.abs(p.l()) < 1e-9 ? Math.log(value / p.m()) / p.s() : (Math.pow(value / p.m(), p.l()) - 1) / (p.l() * p.s());
        return Math.round(z * 100) / 100.0;
    }

    public Double valueAt(Indicator ind, Sex sex, double months, double z) {
        Lms p = at(ind, sex, months);
        if (p == null) return null;
        double v = Math.abs(p.l()) < 1e-9 ? p.m() * Math.exp(p.s() * z) : p.m() * Math.pow(1 + p.l() * p.s() * z, 1 / p.l());
        return Math.round(v * 100) / 100.0;
    }

    /** Linear interpolation between the two nearest table rows. */
    Lms at(Indicator ind, Sex sex, double months) {
        List<Lms> rows = tables.getOrDefault(ind, Map.of()).get(sex);
        if (rows == null || rows.isEmpty() || !covers(months)) return null;
        Lms lo = rows.getFirst(), hi = rows.getLast();
        for (Lms r : rows) {
            if (r.month() <= months) lo = r;
            if (r.month() >= months) { hi = r; break; }
        }
        if (hi.month() == lo.month()) return lo;
        double f = (months - lo.month()) / (hi.month() - lo.month());
        return new Lms(months, lo.l() + f * (hi.l() - lo.l()), lo.m() + f * (hi.m() - lo.m()), lo.s() + f * (hi.s() - lo.s()));
    }

    /** Standard normal CDF (Abramowitz–Stegun 7.1.26, error < 1.5e-7) → percentile 0–100. */
    public static double percentile(double z) {
        double t = 1 / (1 + 0.3275911 * Math.abs(z) / Math.sqrt(2));
        double erf = 1 - t * (0.254829592 + t * (-0.284496736 + t * (1.421413741 + t * (-1.453152027 + t * 1.061405429))))
                * Math.exp(-z * z / 2);
        double cdf = 0.5 * (1 + Math.signum(z) * erf);
        return Math.round(cdf * 1000) / 10.0;
    }

    private void loadBuiltIn() {
        try (var in = new BufferedReader(new InputStreamReader(new ClassPathResource("growth/who-approx.csv").getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] f = line.split(",");
                add(Indicator.valueOf(f[0].toUpperCase(Locale.ROOT)), Sex.valueOf(f[1].toUpperCase(Locale.ROOT)),
                        new Lms(Double.parseDouble(f[2]), Double.parseDouble(f[3]), Double.parseDouble(f[4]), Double.parseDouble(f[5])));
            }
        } catch (IOException e) {
            throw new IllegalStateException("growth/who-approx.csv missing", e);
        }
    }

    /*
     * Files named wfa-boys, wfa-girls, lhfa-boys, lhfa-girls, hcfa-boys, hcfa-girls (.txt or .csv), as downloaded from
     * WHO and saved as text: a header with Day or Month plus L, M and S, separated by tabs, commas or semicolons.
     */
    interface Source { List<String> lines(String name) throws IOException; }

    private void loadOfficial(Source source, String where) {
        Map<Indicator, Map<Sex, List<Lms>>> found = new HashMap<>();
        int files = 0;
        for (Indicator ind : Indicator.values()) for (Sex sex : Sex.values()) {
            String name = ind.name().toLowerCase(Locale.ROOT) + "-" + sex.name().toLowerCase(Locale.ROOT);
            try {
                List<String> lines = source.lines(name);
                if (lines == null) continue;
                List<Lms> rows = parse(lines);
                if (!rows.isEmpty()) {
                    found.computeIfAbsent(ind, k -> new EnumMap<>(Sex.class)).put(sex, rows);
                    files++;
                }
            } catch (Exception e) {
                log.warn("Growth table {} in {} could not be read: {}", name, where, e.getMessage());
            }
        }
        if (files == Indicator.values().length * Sex.values().length) {
            found.forEach((ind, bySex) -> tables.put(ind, new EnumMap<>(bySex)));
            official = true;
            log.info("Using the official WHO growth tables from {}", where);
        } else if (files > 0) {
            log.warn("Only {} of 6 WHO growth tables found in {}; using the built-in approximation", files, where);
        }
    }

    static List<Lms> parse(List<String> lines) {
        List<Lms> out = new ArrayList<>();
        int iAge = -1, iL = -1, iM = -1, iS = -1;
        boolean days = false;
        for (String line : lines) {
            if (line.isBlank()) continue;
            String[] f = line.split("[\\t,;]");
            if (iL < 0) {
                for (int i = 0; i < f.length; i++) {
                    String h = f[i].strip().replace("\"", "").toLowerCase(Locale.ROOT);
                    if (h.equals("day") || h.equals("age (days)")) { iAge = i; days = true; }
                    else if (h.equals("month") || h.equals("age (months)")) iAge = i;
                    else if (h.equals("l")) iL = i;
                    else if (h.equals("m")) iM = i;
                    else if (h.equals("s")) iS = i;
                }
                if (iAge < 0 || iL < 0 || iM < 0 || iS < 0) { iL = -1; }
                continue;
            }
            try {
                double age = Double.parseDouble(f[iAge].strip());
                out.add(new Lms(days ? age / DAYS_PER_MONTH : age, Double.parseDouble(f[iL].strip()), Double.parseDouble(f[iM].strip()),
                        Double.parseDouble(f[iS].strip())));
            } catch (RuntimeException ignored) {
                // notes or footers
            }
        }
        return out;
    }

    private void add(Indicator ind, Sex sex, Lms row) {
        tables.computeIfAbsent(ind, k -> new EnumMap<>(Sex.class)).computeIfAbsent(sex, k -> new ArrayList<>()).add(row);
    }
}
