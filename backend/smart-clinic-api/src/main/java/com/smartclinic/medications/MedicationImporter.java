package com.smartclinic.medications;

import org.springframework.data.mongodb.core.BulkOperations;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.time.Instant;
import java.util.*;

/**
 * Loads drug data from CSV (see resources/medications/README.md). Upserts by external code, so
 * re-importing a newer release updates products instead of duplicating them. Products missing from a
 * new full import are deactivated (not deleted), so old prescriptions keep their references.
 */
@Service
public class MedicationImporter {
    public record Result(int imported, int deactivated, List<String> errors) {}

    private final MongoTemplate mongo;

    public MedicationImporter(MongoTemplate mongo) { this.mongo = mongo; }

    public Result importMedications(String countryCode, Reader csv, String source, String version, boolean demo, String by) throws IOException {
        List<String[]> rows = MedicationCsv.parse(csv);
        List<String> errors = new ArrayList<>();
        Set<String> codes = new HashSet<>();
        BulkOperations bulk = mongo.bulkOps(BulkOperations.BulkMode.UNORDERED, Medication.class);
        int n = 0;
        for (int i = 1; i < rows.size(); i++) {
            String[] r = rows.get(i);
            try {
                if (r.length < 10) throw new IllegalArgumentException("expected 10 columns");
                Medication m = new Medication();
                m.setCountryCode(countryCode);
                m.setExternalCode(r[0].trim());
                m.setBrandName(r[1].trim());
                m.setBrandNameAr(MedicationCsv.blank(r[2]));
                m.setIngredients(MedicationCsv.ingredients(r[3]));
                if (m.getIngredients().isEmpty()) throw new IllegalArgumentException("no ingredients");
                m.setIngredientKey(m.getIngredients().stream().map(Medication.Ingredient::getName).sorted().reduce((a, b) -> a + "+" + b).orElse(""));
                m.setForm(Medication.Form.valueOf(r[4].trim().toUpperCase(Locale.ROOT)));
                m.setStrength(MedicationCsv.blank(r[5]));
                m.setDefaultRoute(MedicationCsv.blank(r[6]));
                m.setAtcCode(MedicationCsv.blank(r[7]));
                m.setPrescriptionOnly(Boolean.parseBoolean(r[8].trim()));
                m.setControlled(Boolean.parseBoolean(r[9].trim()));
                m.setActive(true);
                m.setDatasetVersion(version);
                m.setSearchKeys(MedicationCsv.searchKeys(m));
                codes.add(m.getExternalCode());
                Query q = new Query(Criteria.where("countryCode").is(countryCode).and("externalCode").is(m.getExternalCode()));
                Update u = new Update();
                org.bson.Document doc = new org.bson.Document();
                mongo.getConverter().write(m, doc);
                doc.remove("_id");
                doc.forEach(u::set);
                bulk.upsert(q, u);
                n++;
            } catch (RuntimeException e) {
                errors.add("Line " + (i + 1) + ": " + e.getMessage());
            }
        }
        if (n > 0) bulk.execute();
        long deactivated = mongo.updateMulti(new Query(Criteria.where("countryCode").is(countryCode).and("externalCode").nin(codes).and("active").is(true)),
                new Update().set("active", false), Medication.class).getModifiedCount();
        saveDataset(countryCode, source, version, demo, n, by);
        return new Result(n, (int) deactivated, errors);
    }

    public Result importInteractions(Reader csv, String source, String version, boolean demo, String by) throws IOException {
        List<String[]> rows = MedicationCsv.parse(csv);
        List<String> errors = new ArrayList<>();
        int n = 0;
        for (int i = 1; i < rows.size(); i++) {
            String[] r = rows.get(i);
            try {
                if (r.length < 4) throw new IllegalArgumentException("expected at least 4 columns");
                String x = MedicationCsv.term(r[0]), y = MedicationCsv.term(r[1]);
                if (x.equals(y)) throw new IllegalArgumentException("same term on both sides");
                String a = x.compareTo(y) < 0 ? x : y, b = x.compareTo(y) < 0 ? y : x;
                Query q = new Query(Criteria.where("a").is(a).and("b").is(b));
                Update u = new Update().set("a", a).set("b", b)
                        .set("severity", DrugInteraction.Severity.valueOf(r[2].trim().toUpperCase(Locale.ROOT)))
                        .set("effect", r.length > 3 ? MedicationCsv.blank(r[3]) : null).set("recommendation", r.length > 4 ? MedicationCsv.blank(r[4]) : null)
                        .set("source", r.length > 5 ? MedicationCsv.blank(r[5]) : source).set("datasetVersion", version);
                mongo.upsert(q, u, DrugInteraction.class);
                n++;
            } catch (RuntimeException e) {
                errors.add("Line " + (i + 1) + ": " + e.getMessage());
            }
        }
        saveDataset("INTERACTIONS", source, version, demo, n, by);
        return new Result(n, 0, errors);
    }

    private void saveDataset(String id, String source, String version, boolean demo, int records, String by) {
        var d = new MedicationDataset();
        d.setId(id);
        d.setSource(source);
        d.setVersion(version);
        d.setDemo(demo);
        d.setRecords(records);
        d.setImportedAt(Instant.now());
        d.setImportedBy(by);
        mongo.save(d);
    }












}
