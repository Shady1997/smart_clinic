package com.smartclinic.imports;

import org.apache.poi.ss.usermodel.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Reads an uploaded table (CSV in UTF-8, or the first sheet of an .xlsx) into rows of header → text.
 * Headers are matched loosely: case, spaces, underscores and Arabic header names (الاسم، الهاتف…) all work.
 * Pure apart from POI; unit-tested.
 */
public final class TableReader {
    public static final int MAX_ROWS = 5000;

    private TableReader() {}

    public static List<Map<String, String>> read(String filename, byte[] bytes, Map<String, List<String>> aliases) throws IOException {
        List<List<String>> raw = filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".xlsx") ? xlsx(bytes) : csv(bytes);
        if (raw.isEmpty()) return List.of();
        List<String> header = raw.get(0).stream().map(TableReader::key).toList();
        Map<Integer, String> columns = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            for (var e : aliases.entrySet()) {
                if (e.getValue().stream().map(TableReader::key).anyMatch(header.get(i)::equals)) columns.put(i, e.getKey());
            }
        }
        List<Map<String, String>> rows = new ArrayList<>();
        for (int r = 1; r < raw.size() && rows.size() < MAX_ROWS; r++) {
            List<String> cells = raw.get(r);
            if (cells.stream().allMatch(c -> c == null || c.isBlank())) continue;
            Map<String, String> row = new LinkedHashMap<>();
            row.put("_line", String.valueOf(r + 1));
            columns.forEach((i, name) -> {
                String v = i < cells.size() ? cells.get(i) : null;
                if (v != null && !v.isBlank()) row.put(name, v.strip());
            });
            rows.add(row);
        }
        return rows;
    }

    /** Which known columns were found in the header (for the preview). */
    public static Set<String> recognised(String filename, byte[] bytes, Map<String, List<String>> aliases) throws IOException {
        List<List<String>> raw = filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".xlsx") ? xlsx(bytes) : csv(bytes);
        if (raw.isEmpty()) return Set.of();
        Set<String> out = new LinkedHashSet<>();
        for (String h : raw.get(0)) {
            String k = key(h);
            aliases.forEach((name, list) -> { if (list.stream().map(TableReader::key).anyMatch(k::equals)) out.add(name); });
        }
        return out;
    }

    static String key(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFKC).replace("﻿", "").toLowerCase(Locale.ROOT);
        return n.replaceAll("[\\s_\\-.]+", "");
    }

    /** RFC 4180 CSV: quoted fields, doubled quotes, commas or semicolons (Excel in Arabic locales uses ;). */
    static List<List<String>> csv(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.startsWith("﻿")) text = text.substring(1);
        char sep = detectSeparator(text);
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') { cell.append('"'); i++; }
                    else quoted = false;
                } else cell.append(c);
            } else if (c == '"') {
                quoted = true;
            } else if (c == sep) {
                row.add(cell.toString()); cell.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString()); cell.setLength(0);
                rows.add(row); row = new ArrayList<>();
                if (rows.size() > MAX_ROWS + 1) break;
            } else cell.append(c);
        }
        if (cell.length() > 0 || !row.isEmpty()) { row.add(cell.toString()); rows.add(row); }
        return rows;
    }

    private static char detectSeparator(String text) {
        int nl = text.indexOf('\n');
        String first = nl < 0 ? text : text.substring(0, nl);
        long commas = first.chars().filter(ch -> ch == ',').count();
        long semis = first.chars().filter(ch -> ch == ';').count();
        return semis > commas ? ';' : ',';
    }

    static List<List<String>> xlsx(byte[] bytes) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheetAt(0);
            DataFormatter fmt = new DataFormatter(Locale.ROOT);
            for (Row r : sheet) {
                if (rows.size() > MAX_ROWS + 1) break;
                List<String> cells = new ArrayList<>();
                for (int c = 0; c < Math.max(0, r.getLastCellNum()); c++) {
                    Cell cell = r.getCell(c, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                    if (cell == null) cells.add(null);
                    else if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                        cells.add(cell.getLocalDateTimeCellValue().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
                    } else cells.add(fmt.formatCellValue(cell));
                }
                rows.add(cells);
            }
        }
        return rows;
    }
}
