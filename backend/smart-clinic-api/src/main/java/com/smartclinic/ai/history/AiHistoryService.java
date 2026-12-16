package com.smartclinic.ai.history;

import com.smartclinic.ai.AiTask;
import com.smartclinic.ai.service.AiSuggestion;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How the clinic's AI help is used and how often doctors accept it: per task, per doctor, and the latest requests.
 * A low acceptance rate on a task means the suggestions aren't useful there (or need a better model or prompt).
 */
@Service
public class AiHistoryService {
    public record Tally(String key, String label, long requests, long accepted, long rejected, long pending, Double acceptanceRate) {}
    public record Row(String id, Instant at, AiTask task, String patientId, String patientName, String requestedByName, AiSuggestion.Status status,
                      String routing, String model, long latencyMs, int accepted, int rejected, int pending, int unsupported, String summary) {}
    public record History(int days, long requests, long failed, long items, long accepted, long rejected, long pending, Double acceptanceRate,
                          long unsupportedItems, long averageLatencyMs, List<Tally> byTask, List<Tally> byDoctor, List<Row> recent) {}

    static final int MAX_DAYS = 365;

    private final MongoTemplate mongo;
    private final PatientClinicLinkRepository links;

    public AiHistoryService(MongoTemplate mongo, PatientClinicLinkRepository links) {
        this.mongo = mongo;
        this.links = links;
    }

    public History history(TenantContext ctx, int days, AiTask task) {
        int d = Math.max(1, Math.min(days, MAX_DAYS));
        Criteria c = Criteria.where("clinicId").is(ctx.clinicId()).and("createdAt").gte(Instant.now().minus(d, ChronoUnit.DAYS));
        if (task != null) c = c.and("task").is(task);
        List<AiSuggestion> list = mongo.find(new Query(c).with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(5000), AiSuggestion.class);
        return summarize(d, list, id -> links.findByClinicIdAndPatientId(ctx.clinicId(), id).map(l -> l.getDemographics().getFullName()).orElse(null));
    }

    static History summarize(int days, List<AiSuggestion> list, java.util.function.Function<String, String> patientName) {
        long failed = 0, items = 0, acc = 0, rej = 0, pend = 0, unsupported = 0, latency = 0;
        Map<String, long[]> byTask = new LinkedHashMap<>(), byDoctor = new LinkedHashMap<>();
        Map<String, String> doctorNames = new HashMap<>();
        for (AiSuggestion s : list) {
            if (s.getStatus() == AiSuggestion.Status.FAILED) failed++;
            latency += s.getLatencyMs();
            int[] n = counts(s);
            items += n[0] + n[1] + n[2];
            acc += n[0];
            rej += n[1];
            pend += n[2];
            unsupported += n[3];
            add(byTask, s.getTask() == null ? "UNKNOWN" : s.getTask().name(), n);
            String doc = s.getRequestedBy() == null ? "?" : s.getRequestedBy();
            doctorNames.putIfAbsent(doc, s.getRequestedByName());
            add(byDoctor, doc, n);
        }
        List<Tally> tasks = new ArrayList<>(), doctors = new ArrayList<>();
        byTask.forEach((k, v) -> tasks.add(tally(k, k, v)));
        byDoctor.forEach((k, v) -> doctors.add(tally(k, doctorNames.get(k), v)));
        doctors.sort((a, b) -> Long.compare(b.requests(), a.requests()));
        Map<String, String> names = new HashMap<>();
        List<Row> recent = list.stream().limit(100).map(s -> {
            int[] n = counts(s);
            String name = s.getPatientId() == null ? null : names.computeIfAbsent(s.getPatientId(), patientName);
            return new Row(s.getId(), s.getCreatedAt(), s.getTask(), s.getPatientId(), name, s.getRequestedByName(), s.getStatus(), s.getRouting(),
                    s.getModel(), s.getLatencyMs(), n[0], n[1], n[2], n[3], s.getSummary() == null ? null : s.getSummary().length() > 200 ? s.getSummary().substring(0, 200) + "…" : s.getSummary());
        }).toList();
        return new History(days, list.size(), failed, items, acc, rej, pend, rate(acc, rej), unsupported,
                list.isEmpty() ? 0 : latency / list.size(), tasks, doctors, recent);
    }

    /** accepted, rejected, pending, unsupported. */
    static int[] counts(AiSuggestion s) {
        int a = 0, r = 0, p = 0, u = 0;
        for (var it : s.getItems()) {
            if (it.isUnsupported()) u++;
            switch (it.getDecision() == null ? AiSuggestion.Item.Decision.PENDING : it.getDecision()) {
                case ACCEPTED -> a++;
                case REJECTED -> r++;
                default -> p++;
            }
        }
        return new int[]{a, r, p, u};
    }

    private static void add(Map<String, long[]> m, String key, int[] n) {
        long[] v = m.computeIfAbsent(key, k -> new long[4]);
        v[0]++;
        v[1] += n[0];
        v[2] += n[1];
        v[3] += n[2];
    }

    private static Tally tally(String key, String label, long[] v) { return new Tally(key, label, v[0], v[1], v[2], v[3], rate(v[1], v[2])); }

    /** Share of decided items that were accepted; null until something was decided. */
    static Double rate(long accepted, long rejected) {
        long decided = accepted + rejected;
        return decided == 0 ? null : Math.round(accepted * 1000.0 / decided) / 10.0;
    }
}
