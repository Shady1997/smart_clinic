package com.smartclinic.surveys;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.automation.AutomationTrigger;
import com.smartclinic.automation.ClinicEvent;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.config.AppProperties;
import com.smartclinic.messaging.PatientMessenger;
import com.smartclinic.tasks.StaffTask;
import com.smartclinic.tasks.StaffTaskService;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class SurveyService {
    static final Duration LINK_VALID = Duration.ofDays(14);
    /** 1–2 stars: the clinic manager gets a task to call the patient back. */
    static final int LOW_RATING = 2;

    public record PublicSurvey(String clinicName, String doctorName, String patientFirstName, boolean answered) {}
    public record Answer(Integer rating, Integer recommend, String comment, Boolean allowPublish) {}
    public record Stats(long answered, double averageRating, long promoters, long detractors, int nps, long published) {}
    public record PublicReview(String name, int rating, String comment, Instant at, String clinicReply) {}
    public record PublicReviews(double average, long count, List<PublicReview> items) {}

    private final MongoTemplate mongo;
    private final PatientMessenger messenger;
    private final StaffTaskService tasks;
    private final ClinicRepository clinics;
    private final ApplicationEventPublisher events;
    private final AuditService audit;
    private final String baseUrl;

    public SurveyService(MongoTemplate mongo, PatientMessenger messenger, StaffTaskService tasks, ClinicRepository clinics,
                         ApplicationEventPublisher events, AuditService audit, AppProperties props) {
        this.mongo = mongo;
        this.messenger = messenger;
        this.tasks = tasks;
        this.clinics = clinics;
        this.events = events;
        this.audit = audit;
        this.baseUrl = props.web() == null || props.web().baseUrl() == null ? "" : props.web().baseUrl().replaceAll("/+$", "");
    }

    /** Sends the survey for a completed appointment (once). Returns false if it was already sent. */
    public boolean requestFor(String organizationId, String clinicId, String appointmentId, Set<PatientMessenger.Channel> channels) {
        Appointment a = mongo.findOne(new Query(Criteria.where("_id").is(appointmentId).and("clinicId").is(clinicId)), Appointment.class);
        if (a == null) return false;
        String token = Tokens.newToken();
        var s = new SurveyResponse();
        s.setOrganizationId(organizationId);
        s.setClinicId(clinicId);
        s.setAppointmentId(appointmentId);
        s.setPatientId(a.getPatientId());
        s.setPatientName(a.getPatientName());
        s.setDoctorId(a.getDoctorId());
        s.setDoctorName(a.getDoctorName());
        s.setTokenHash(Tokens.sha256(token));
        s.setExpiresAt(Instant.now().plus(LINK_VALID));
        try {
            mongo.insert(s);
        } catch (DuplicateKeyException e) {
            return false;
        }
        String link = baseUrl + "/survey/" + token;
        boolean ar = !"en".equals(Optional.ofNullable(mongo.findOne(new Query(Criteria.where("clinicId").is(clinicId).and("patientId").is(a.getPatientId())),
                com.smartclinic.patients.domain.PatientClinicLink.class)).map(l -> l.getDemographics() == null ? null : l.getDemographics().getPreferredLanguage()).orElse("ar"));
        String text = ar ? "مرحبًا {firstName}، شكرًا لزيارتك {clinic}. كيف كانت تجربتك؟ رأيك يهمنا (دقيقة واحدة): {link}"
                : "Hello {firstName}, thank you for visiting {clinic}. How was your visit? It takes one minute: {link}";
        messenger.send(organizationId, clinicId, a.getPatientId(), channels, text, Map.of("link", link, "doctor", Objects.toString(a.getDoctorName(), "")));
        return true;
    }

    public PublicSurvey open(String token) {
        var s = byToken(token);
        String clinic = clinics.findById(s.getClinicId()).map(c -> c.getName()).orElse("");
        String first = s.getPatientName() == null ? null : s.getPatientName().strip().split("\\s+")[0];
        return new PublicSurvey(clinic, s.getDoctorName(), first, s.getStatus() == SurveyResponse.Status.ANSWERED);
    }

    public void answer(String token, Answer in) {
        var s = byToken(token);
        if (s.getStatus() == SurveyResponse.Status.ANSWERED) throw invalid("Thank you — this survey was already answered.");
        if (in.rating() == null || in.rating() < 1 || in.rating() > 5) throw invalid("Choose from 1 to 5 stars.");
        if (in.recommend() != null && (in.recommend() < 0 || in.recommend() > 10)) throw invalid("Choose a number from 0 to 10.");
        String comment = in.comment() == null || in.comment().isBlank() ? null : in.comment().strip();
        if (comment != null && comment.length() > 1000) throw invalid("Your comment can be up to 1000 characters.");
        s.setRating(in.rating());
        s.setRecommend(in.recommend());
        s.setComment(comment);
        s.setAllowPublish(Boolean.TRUE.equals(in.allowPublish()));
        s.setStatus(SurveyResponse.Status.ANSWERED);
        s.setSubmittedAt(Instant.now());
        s.setPublicName(publicName(s.getPatientName()));
        mongo.save(s);
        audit.recordScoped(null, s.getOrganizationId(), s.getClinicId(), "SURVEY_ANSWERED", "SurveyResponse", s.getId(), AuditOutcome.SUCCESS,
                Map.of("rating", s.getRating()));
        if (s.getRating() <= LOW_RATING) {
            tasks.system(s.getOrganizationId(), s.getClinicId(), StaffTask.Source.SURVEY, "Unhappy patient — call back (" + s.getRating() + "/5)",
                    comment, s.getPatientId(), s.getPatientName(), Instant.now().plus(Duration.ofHours(24)), StaffTask.Priority.HIGH, null, null);
            events.publishEvent(new ClinicEvent(AutomationTrigger.SURVEY_LOW_SCORE, s.getOrganizationId(), s.getClinicId(), s.getPatientId(),
                    "survey:" + s.getId(), Map.of("doctorId", Objects.toString(s.getDoctorId(), ""), "doctor", Objects.toString(s.getDoctorName(), ""))));
        }
    }

    public List<SurveyResponse> list(TenantContext ctx, boolean lowOnly) {
        Criteria c = Criteria.where("clinicId").is(ctx.clinicId()).and("status").is(SurveyResponse.Status.ANSWERED);
        if (lowOnly) c = c.and("rating").lte(LOW_RATING);
        return mongo.find(new Query(c).with(Sort.by(Sort.Direction.DESC, "submittedAt")).limit(300), SurveyResponse.class);
    }

    public Stats stats(TenantContext ctx) {
        var all = mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("status").is(SurveyResponse.Status.ANSWERED)), SurveyResponse.class);
        return stats(all);
    }

    static Stats stats(List<SurveyResponse> all) {
        double avg = all.stream().filter(x -> x.getRating() != null).mapToInt(SurveyResponse::getRating).average().orElse(0);
        var rec = all.stream().map(SurveyResponse::getRecommend).filter(Objects::nonNull).toList();
        long promoters = rec.stream().filter(r -> r >= 9).count();
        long detractors = rec.stream().filter(r -> r <= 6).count();
        int nps = rec.isEmpty() ? 0 : (int) Math.round(100.0 * (promoters - detractors) / rec.size());
        long published = all.stream().filter(SurveyResponse::isPublished).count();
        return new Stats(all.size(), Math.round(avg * 10) / 10.0, promoters, detractors, nps, published);
    }

    public SurveyResponse moderate(TenantContext ctx, String id, boolean publish, String reply) {
        var s = mongo.findOne(new Query(Criteria.where("_id").is(id).and("clinicId").is(ctx.clinicId())), SurveyResponse.class);
        if (s == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This review was not found.");
        if (publish && !s.isAllowPublish()) throw invalid("The patient did not allow this review to be shown publicly.");
        s.setPublished(publish);
        if (reply != null) s.setClinicReply(reply.isBlank() ? null : reply.strip().length() > 500 ? reply.strip().substring(0, 500) : reply.strip());
        s = mongo.save(s);
        audit.record(publish ? "REVIEW_PUBLISHED" : "REVIEW_HIDDEN", "SurveyResponse", id, AuditOutcome.SUCCESS, Map.of());
        return s;
    }

    /** For the clinic's website: approved reviews and the average of all answered surveys. */
    public PublicReviews publicReviews(String clinicId) {
        var all = mongo.find(new Query(Criteria.where("clinicId").is(clinicId).and("status").is(SurveyResponse.Status.ANSWERED)), SurveyResponse.class);
        var items = all.stream().filter(SurveyResponse::isPublished).sorted(Comparator.comparing(SurveyResponse::getSubmittedAt).reversed()).limit(20)
                .map(s -> new PublicReview(s.getPublicName(), s.getRating(), s.getComment(), s.getSubmittedAt(), s.getClinicReply())).toList();
        double avg = all.stream().filter(x -> x.getRating() != null).mapToInt(SurveyResponse::getRating).average().orElse(0);
        return new PublicReviews(Math.round(avg * 10) / 10.0, all.size(), items);
    }

    /** "Mona Ahmed Ali" → "Mona A." */
    static String publicName(String full) {
        if (full == null || full.isBlank()) return null;
        String[] p = full.strip().split("\\s+");
        return p.length == 1 ? p[0] : p[0] + " " + p[1].charAt(0) + ".";
    }

    private SurveyResponse byToken(String token) {
        var s = token == null ? null : mongo.findOne(new Query(Criteria.where("tokenHash").is(Tokens.sha256(token))), SurveyResponse.class);
        if (s == null || (s.getStatus() != SurveyResponse.Status.ANSWERED && s.getExpiresAt().isBefore(Instant.now()))) {
            throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This survey link has expired.");
        }
        return s;
    }

    static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
