package com.smartclinic.followup;

import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.jobs.JobHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Scheduled steps of a follow-up plan (all idempotent: each checks the current state first). */
@Configuration
public class FollowUpJobs {
    public static final String CHECKIN_DUE = "FOLLOWUP_CHECKIN_DUE";
    public static final String CHECKIN_MISSED = "FOLLOWUP_CHECKIN_MISSED";
    public static final String END = "FOLLOWUP_END";

    @Bean
    JobHandler followUpCheckInDue(FollowUpService s) {
        return handler(CHECKIN_DUE, j -> s.checkInDue(j.getPayload().get("planId"), j.getPayload().get("checkInId")));
    }

    @Bean
    JobHandler followUpCheckInMissed(FollowUpService s) {
        return handler(CHECKIN_MISSED, j -> s.checkInMissed(j.getPayload().get("planId"), j.getPayload().get("checkInId")));
    }

    @Bean
    JobHandler followUpEnd(FollowUpService s) {
        return handler(END, j -> s.complete(j.getPayload().get("planId")));
    }

    private static JobHandler handler(String type, java.util.function.Consumer<BackgroundJob> body) {
        return new JobHandler() {
            @Override public String type() { return type; }
            @Override public void handle(BackgroundJob job) { body.accept(job); }
        };
    }
}
