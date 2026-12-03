package com.smartclinic.jobs;

public interface JobHandler {
    String type();

    /** Must be idempotent: a job can run more than once after a crash or timeout. */
    void handle(BackgroundJob job) throws Exception;

    /** Called once when the job has failed for the last time. */
    default void onDead(BackgroundJob job) {}
}
